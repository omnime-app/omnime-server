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

/**
 * 근무표에 들어오는 입력의 검사 — 근무할 멤버, 특정 날 인원, 크기 상한. 만들기와 멤버 넣기가 같은 검사를 쓴다.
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
        List<String> positions = input.positionIds() == null
                ? List.of()
                : input.positionIds().stream().distinct().toList();
        positions.forEach(position -> {
            if (position == null || roster.rules().position(position).isEmpty()) {
                throw new InvalidRosterException(Reason.UNKNOWN_POSITION, "unknown position");
            }
        });
        Integer weeklyMax = input.weeklyMaxDays();
        if (weeklyMax != null && (weeklyMax < 0 || weeklyMax > RosterMember.MAX_WEEKLY_DAYS)) {
            throw new InvalidRosterException(Reason.INVALID_WEEKLY_MAX, "weekly max must be between 0 and 7");
        }
        return existing == null
                ? RosterMember.newAccount(input.userId(), positions, weeklyMax, joined)
                : new RosterMember(existing.memberId(), input.userId(), positions, weeklyMax, joined);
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
