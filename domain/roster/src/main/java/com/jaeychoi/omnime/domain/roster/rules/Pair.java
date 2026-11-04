package com.jaeychoi.omnime.domain.roster.rules;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException.Reason;

/**
 * 짝 하나 — 두 사람과 선택 기간. 함께 근무는 <b>방향이 있다</b>: "하은이 근무하는 날 서연도 반드시"처럼 {@code first}가 근무하면
 * {@code second}가 같은 날 같은 근무에 있어야 하고, 그 반대는 묻지 않는다(교육하는 사람은 혼자 근무할 수 있다). 따로 근무는 방향이
 * 없다.
 *
 * <p><b>사람({@code first}·{@code second})이 무슨 번호인지는 짝을 든 쪽이 정한다</b>(임시 멤버 서버 2, 11-04). 근무 규칙(모임 틀)의 짝은
 * 회원 번호다 — 앱도 그 번호로 고른다. 근무표의 짝은 그 근무표의 근무 멤버 번호다 — 임시 멤버도 짝이 될 수 있고, 만들 때 근무 규칙의 짝을
 * {@link #toMembers}로 옮겨 담는다. 계산·검사는 근무할 멤버끼리의 짝만 본다({@link #among}).
 *
 * @param from 이날부터만 건다. 비면 처음부터
 * @param to 이날까지만 건다. 비면 끝까지
 */
public record Pair(PairKind kind, UUID first, UUID second, LocalDate from, LocalDate to, boolean hard) {

    public Pair {
        if (kind == null || first == null || second == null || first.equals(second)) {
            throw new InvalidRuleBookException(Reason.INVALID_PAIR, "a pair needs a kind and two different members");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidRuleBookException(Reason.INVALID_PAIR, "pair range ends before it starts");
        }
    }

    public boolean covers(LocalDate date) {
        return (from == null || !date.isBefore(from)) && (to == null || !date.isAfter(to));
    }

    public boolean involves(UUID memberId) {
        return first.equals(memberId) || second.equals(memberId);
    }

    /**
     * 같은 짝인가 — 종류와 두 사람이 같다(따로 근무는 방향이 없어 순서를 묻지 않는다). 기간·반드시는 보지 않는다 — 같은 두 사람을 같은 종류로 두
     * 번 묶지 않는다.
     */
    public boolean samePeopleAs(Pair other) {
        if (kind != other.kind) {
            return false;
        }
        boolean same = first.equals(other.first) && second.equals(other.second);
        return same || (kind == PairKind.APART && first.equals(other.second) && second.equals(other.first));
    }

    /**
     * 계산·검사가 거는 짝 — 두 사람이 모두 {@code members}(근무 멤버 번호, 보통 지금 근무할 멤버)인 짝만 그대로. 근무표에서 빠진 사람이 든 짝은
     * 묻지 않는다. 짝 하나씩 보는 쪽(부딪힌 짝 번호를 근무 규칙의 차례로 적는 계산기)은 {@link #among(Collection)}을 쓴다.
     */
    public static List<Pair> among(List<Pair> pairs, Collection<RosterMember> members) {
        return pairs.stream().filter(pair -> pair.among(members)).toList();
    }

    /** 두 사람이 모두 {@code members}에 있나(근무 멤버 번호로 견준다). */
    public boolean among(Collection<RosterMember> members) {
        return hasMember(members, first) && hasMember(members, second);
    }

    /**
     * 근무 규칙(회원 번호)의 짝을 근무표(근무 멤버 번호)로 옮긴다 — 두 사람이 모두 {@code members}의 회원 멤버인 짝만, 차례 그대로. 근무할 멤버가
     * 아닌 모임 멤버가 든 짝은 담지 않는다(근무표에서는 쓰이지 않는다).
     */
    public static List<Pair> toMembers(List<Pair> accountPairs, Collection<RosterMember> members) {
        return accountPairs.stream()
                .flatMap(pair -> pair.toMembers(members).stream())
                .toList();
    }

    /** 이 짝 하나를 근무 멤버 번호로({@link #toMembers(List, Collection)}). 둘 중 하나라도 회원 멤버가 아니면 비어 있다. */
    public Optional<Pair> toMembers(Collection<RosterMember> members) {
        Optional<UUID> firstMember = memberOfAccount(members, first);
        Optional<UUID> secondMember = memberOfAccount(members, second);
        if (firstMember.isEmpty() || secondMember.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Pair(kind, firstMember.get(), secondMember.get(), from, to, hard));
    }

    private static boolean hasMember(Collection<RosterMember> members, UUID memberId) {
        return members.stream().anyMatch(member -> member.memberId().equals(memberId));
    }

    private static Optional<UUID> memberOfAccount(Collection<RosterMember> members, UUID userId) {
        return members.stream()
                .filter(member -> member.isAccount(userId))
                .map(RosterMember::memberId)
                .findFirst();
    }
}
