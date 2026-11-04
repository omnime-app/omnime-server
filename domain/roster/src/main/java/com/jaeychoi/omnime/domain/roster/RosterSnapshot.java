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

    /** 이 회원의 멤버 줄(빠진 줄 포함). */
    public Optional<RosterMember> memberOf(UUID userId) {
        return members.stream().filter(member -> member.isAccount(userId)).findFirst();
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

    /** 이 근무 멤버의 회원 번호. 이 근무표에 없는 번호면 비어 있다. */
    public Optional<UUID> accountOf(UUID memberId) {
        return member(memberId).map(RosterMember::accountId);
    }
}
