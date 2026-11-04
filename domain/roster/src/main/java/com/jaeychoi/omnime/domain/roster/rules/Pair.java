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
 * <p>사람({@code first}·{@code second})은 회원 번호다 — 근무 규칙 틀에서 오고 앱에도 그대로 나간다. 근무표 안에서 칸과 견줄 때는 {@link
 * #onMembers}로 근무 멤버 번호로 옮긴다.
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
     * 근무표가 계산에 쓰는 짝 — 근무 규칙의 짝은 회원 번호로 사람을 적는다(근무 규칙 틀에서 복사해 온다, 모임 멤버면 누구나). 계산은 칸처럼 근무
     * 멤버 번호로 세므로 두 사람을 {@code members}의 근무 멤버 번호로 옮긴다. 둘 중 하나라도 {@code members}에 없으면 그 짝은 빠진다 — 근무할
     * 멤버가 아닌 사람이 든 짝은 지금도 묻지 않는다. 차례는 근무 규칙의 차례 그대로다.
     */
    public static List<Pair> onMembers(List<Pair> pairs, Collection<RosterMember> members) {
        return pairs.stream().flatMap(pair -> pair.onMembers(members).stream()).toList();
    }

    /** 이 짝 하나를 근무 멤버 번호로({@link #onMembers(List, Collection)}). 둘 중 하나라도 {@code members}에 없으면 비어 있다. */
    public Optional<Pair> onMembers(Collection<RosterMember> members) {
        UUID firstMember = memberOf(members, first);
        UUID secondMember = memberOf(members, second);
        if (firstMember == null || secondMember == null) {
            return Optional.empty();
        }
        return Optional.of(new Pair(kind, firstMember, secondMember, from, to, hard));
    }

    private static UUID memberOf(Collection<RosterMember> members, UUID userId) {
        return members.stream()
                .filter(member -> member.isAccount(userId))
                .map(RosterMember::memberId)
                .findFirst()
                .orElse(null);
    }
}
