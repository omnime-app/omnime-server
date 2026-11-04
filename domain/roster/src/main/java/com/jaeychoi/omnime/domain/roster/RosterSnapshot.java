package com.jaeychoi.omnime.domain.roster;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 근무표와 그 근무할 멤버·특정 날 인원·다듬기 revision의 배정을 한 번에 읽은 것.
 *
 * <p>칸·신청의 사람은 근무 멤버 번호다({@link RosterMember}). 회원 번호와 오가는 일은 {@link #memberOf}·{@link #accountOf}로만 한다.
 */
public record RosterSnapshot(
        Roster roster, List<RosterMember> members, List<DayDemand> dayDemands, List<RosterAssignment> assignments) {

    public RosterSnapshot {
        members = List.copyOf(members);
        dayDemands = List.copyOf(dayDemands);
        assignments = List.copyOf(assignments);
    }

    /** 이 회원의 멤버 줄(빠진 줄 포함). 임시 멤버는 회원이 아니라 나오지 않는다. */
    public Optional<RosterMember> memberOf(UUID userId) {
        return members.stream().filter(member -> member.isAccount(userId)).findFirst();
    }

    /**
     * 앱이 {@code userId}로 가리킨 사람의 줄(빠진 줄 포함) — 회원이면 그 회원의 줄, 아니면 그 번호의 임시 멤버 줄({@link
     * RosterMember#personId}). 칸 주인처럼 회원·임시 멤버를 함께 받는 입력만 쓴다 — 회원에게만 하는 일은 {@link #memberOf}다.
     */
    public Optional<RosterMember> personOf(UUID userId) {
        return members.stream().filter(member -> member.isPerson(userId)).findFirst();
    }

    /** 이 근무표의 임시 멤버 줄(빠진 줄 포함). */
    public List<RosterMember> guests() {
        return members.stream().filter(RosterMember::guest).toList();
    }

    /** 이 근무 멤버 번호의 줄. */
    public Optional<RosterMember> member(UUID memberId) {
        return members.stream()
                .filter(member -> member.memberId().equals(memberId))
                .findFirst();
    }

    /** 근무 멤버 번호 ↔ 회원 번호(빠진 줄 포함). */
    public MemberAccounts accounts() {
        return MemberAccounts.of(members);
    }

    /** 이 근무 멤버의 회원 번호. 이 근무표에 없는 번호이거나 임시 멤버면 비어 있다. */
    public Optional<UUID> accountOf(UUID memberId) {
        return member(memberId).map(RosterMember::accountId);
    }
}
