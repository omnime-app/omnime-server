package com.jaeychoi.omnime.domain.roster.manage;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException;
import com.jaeychoi.omnime.domain.roster.rules.Pair;

/**
 * 근무표에 들어오는 입력의 검사 — 근무할 멤버(회원·임시), 임시 멤버가 든 짝, 특정 날 인원, 크기 상한. 만들기와 멤버 넣기가 같은 검사를
 * 쓴다. 상한은 회원 멤버와 임시 멤버를 함께 센다(화면 Q3 — 모임 멤버 한도에는 임시 멤버가 들지 않는다).
 *
 * @param roster 입력이 들어갈 근무표(규칙·기간)
 */
record RosterInputs(Roster roster, RosterLimits limits) {

    /**
     * 입력을 멤버 줄로 — 이미 이 근무표에 있는 회원이면({@code existing}) 그 근무 멤버 번호를 그대로 쓰고, 처음이면 새 번호를 받는다.
     *
     * @throws InvalidRosterException 모임 멤버가 아니거나, 없는 포지션이거나, 한 주 최대가 0~7 밖이다
     */
    RosterMember member(RosterTeam team, MemberInput input, MemberJoin joined, RosterMember existing) {
        if (input.userId() == null || !team.memberIds().contains(input.userId())) {
            throw new InvalidRosterException(Reason.NOT_TEAM_MEMBER, "roster members must be team members");
        }
        List<String> positions = positionsOf(input.positionIds());
        Integer weeklyMax = weeklyMaxOf(input.weeklyMaxDays());
        return existing == null
                ? RosterMember.newAccount(input.userId(), positions, weeklyMax, joined)
                : new RosterMember(existing.memberId(), input.userId(), positions, weeklyMax, joined);
    }

    /**
     * 임시 멤버 입력을 멤버 줄로 — 처음이면 새 번호, 고치는 것이면({@code existing}) 그 번호·들어온 때 그대로. 이름이 같은 근무표의 다른 임시
     * 멤버({@code others}, 빠진 줄 포함 — 저장소의 유일 조건과 같다)와 겹치면 막는다. 회원 멤버와 같은 이름은 된다(화면이 "임시"로 가른다).
     *
     * @throws InvalidRosterException 이름이 규칙 밖이거나 겹친다, 없는 포지션이다, 한 주 최대가 0~7 밖이다
     */
    RosterMember guest(GuestInput input, MemberJoin joined, RosterMember existing, List<RosterMember> others) {
        String name = RosterMember.guestNameOf(input.name());
        boolean taken = others.stream()
                .filter(RosterMember::guest)
                .filter(other -> existing == null || !other.memberId().equals(existing.memberId()))
                .anyMatch(other -> other.guestName().equals(name));
        if (taken) {
            throw new InvalidRosterException(Reason.DUPLICATE_GUEST_NAME, "a guest with this name is on the roster");
        }
        List<String> positions = positionsOf(input.positionIds());
        Integer weeklyMax = weeklyMaxOf(input.weeklyMaxDays());
        if (existing == null) {
            return RosterMember.newGuest(name, positions, weeklyMax, joined);
        }
        return existing.renamed(name).edited(positions, weeklyMax, existing.joined());
    }

    private List<String> positionsOf(List<String> positionIds) {
        List<String> positions = positionIds == null
                ? List.of()
                : positionIds.stream().distinct().toList();
        positions.forEach(position -> {
            if (position == null || roster.rules().position(position).isEmpty()) {
                throw new InvalidRosterException(Reason.UNKNOWN_POSITION, "unknown position");
            }
        });
        return positions;
    }

    private static Integer weeklyMaxOf(Integer weeklyMax) {
        if (weeklyMax != null && (weeklyMax < 0 || weeklyMax > RosterMember.MAX_WEEKLY_DAYS)) {
            throw new InvalidRosterException(Reason.INVALID_WEEKLY_MAX, "weekly max must be between 0 and 7");
        }
        return weeklyMax;
    }

    /**
     * 임시 멤버가 든 짝을 근무 멤버 번호의 짝으로 — 사람은 회원 번호(그 회원의 지금 근무할 멤버), 근무 멤버 번호, 또는 같은 요청의 임시 멤버 이름
     * 중 정확히 하나로 가리킨다. 둘 중 하나 이상이 임시 멤버여야 한다 — 회원끼리 짝은 근무 규칙에서 정한다.
     *
     * @param members 사람을 찾을 근무 멤버 줄(지금 근무할 멤버만)
     * @throws InvalidRosterException 가리킨 사람이 이 근무표의 근무할 멤버가 아니다({@code NOT_ROSTER_MEMBER})
     * @throws com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException 사람이 없거나 같거나, 임시 멤버가 없거나, 기간이 거꾸로다
     *     ({@code INVALID_PAIR})
     */
    static Pair guestPair(GuestPairInput input, List<RosterMember> members) {
        RosterMember first = personOf(input.first(), members);
        RosterMember second = personOf(input.second(), members);
        if (!first.guest() && !second.guest()) {
            throw new InvalidRuleBookException(
                    InvalidRuleBookException.Reason.INVALID_PAIR, "a roster-only pair needs a guest");
        }
        return new Pair(
                input.kind(),
                first.memberId(),
                second.memberId(),
                input.from(),
                input.to(),
                input.hard() == null || input.hard());
    }

    private static RosterMember personOf(GuestPairInput.Person person, List<RosterMember> members) {
        if (person == null) {
            throw new InvalidRuleBookException(InvalidRuleBookException.Reason.INVALID_PAIR, "a pair needs two people");
        }
        int given = (person.userId() == null ? 0 : 1)
                + (person.memberId() == null ? 0 : 1)
                + (person.guestName() == null ? 0 : 1);
        if (given != 1) {
            throw new InvalidRuleBookException(
                    InvalidRuleBookException.Reason.INVALID_PAIR,
                    "a pair person is one of a user, a member or a guest name");
        }
        return members.stream()
                .filter(member -> person.userId() != null
                        ? member.isAccount(person.userId())
                        : person.memberId() != null
                                ? member.memberId().equals(person.memberId())
                                : member.guest()
                                        && member.guestName()
                                                .equals(person.guestName().strip()))
                .findFirst()
                .orElseThrow(() -> new InvalidRosterException(Reason.NOT_ROSTER_MEMBER, "not a member of this roster"));
    }

    /** @throws InvalidRosterException 근무할 멤버가 상한(사람 수·사람 × 날 수)을 넘는다(S7) */
    void requireWithinLimits(int memberCount) {
        if (memberCount > limits.maxMembers()) {
            throw new InvalidRosterException(
                    Reason.MEMBER_LIMIT,
                    "a roster takes at most " + limits.maxMembers() + " members",
                    limits.maxMembers());
        }
        if ((long) memberCount * roster.days() > limits.maxMemberDays()) {
            throw new InvalidRosterException(
                    Reason.MEMBER_DAYS_LIMIT,
                    "members x days exceeds " + limits.maxMemberDays(),
                    limits.maxMemberDays());
        }
    }

    /** 특정 날 인원 한 날치 — 기간 안, 있는 근무·포지션, 0~99, 칸이 겹치지 않음. */
    List<DayDemand> dayDemands(List<DayDemand> entries) {
        Set<String> seen = new HashSet<>();
        for (DayDemand entry : entries) {
            requireInPeriod(entry.date());
            requireShift(entry.shiftId());
            requirePosition(entry.positionId());
            if (entry.count() < 0 || entry.count() > DayDemand.MAX_COUNT) {
                throw new InvalidRosterException(Reason.INVALID_COUNT, "day demand must be between 0 and 99");
            }
            if (!seen.add(entry.date() + "/" + entry.shiftId() + "/" + entry.positionId())) {
                throw new InvalidRosterException(Reason.DUPLICATE_CELL, "day demand cell appears twice");
            }
        }
        return List.copyOf(entries);
    }

    /**
     * 칸이 가리키는 근무 시간대가 이 근무표의 규칙에 있나. 요청이 틀린 것이라 근무 규칙의 형 오류({@code ROSTER_RULES_*})가 아니라 근무표
     * 오류(400 {@code ROSTER_UNKNOWN_SHIFT})다.
     */
    void requireShift(String shiftId) {
        if (shiftId == null
                || roster.rules().shifts().stream()
                        .noneMatch(shift -> shift.id().equals(shiftId))) {
            throw new InvalidRosterException(Reason.UNKNOWN_SHIFT, "unknown shift");
        }
    }

    /** 칸의 포지션 — 포지션이 있는 근무 규칙이면 있는 포지션, 없는 근무 규칙이면 비어 있어야 한다(400 {@code ROSTER_UNKNOWN_POSITION}). */
    void requirePosition(String positionId) {
        boolean ok = roster.rules().hasPositions()
                ? positionId != null && roster.rules().position(positionId).isPresent()
                : positionId == null;
        if (!ok) {
            throw new InvalidRosterException(Reason.UNKNOWN_POSITION, "unknown position");
        }
    }

    void requireInPeriod(LocalDate date) {
        if (date == null || !roster.contains(date)) {
            throw new InvalidRosterException(Reason.DATE_OUTSIDE_PERIOD, "date is outside the roster period");
        }
    }

    static void requireDistinct(List<UUID> userIds) {
        if (new HashSet<>(userIds).size() != userIds.size()) {
            throw new InvalidRosterException(Reason.DUPLICATE_MEMBER, "a member appears twice");
        }
    }
}
