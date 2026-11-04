package com.jaeychoi.omnime.domain.roster;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 근무표 경계(서버 설계 2절 "근무표 경계") — 같은 모임의 <b>게시된</b> 다른 근무표에서 같은 사람이 한 근무. 연속·휴식은 앞뒤 근무표로 이어
 * 세고, 한 달 야간은 그 달 전체, 한 주는 월~일 전체를 센다. 다듬는 중인 근무표는 세지 않는다.
 *
 * <p>사람은 <b>이 근무표의 근무 멤버 번호</b>다. 근무 멤버 번호는 근무표마다 달라서, 다른 근무표의 근무는 회원 번호로 읽어({@link
 * Accounts}) 이 근무표의 멤버로 옮긴다({@link Accounts#forMembers}). 회원이 아닌 멤버에게는 이웃이 없다.
 *
 * @param shifts 둘레(앞뒤 몇 날·그 달·그 주)의 근무
 * @param covered 사람마다 다른 게시된 근무표가 덮는 날 — 근무표 경계에 걸친 주도 그 날들이 덮여 있으면 온전한 주로 보고 한 주 최소를 센다
 */
public record PublishedNeighbours(List<Shift> shifts, Map<UUID, Set<LocalDate>> covered) {

    public static final PublishedNeighbours NONE = new PublishedNeighbours(List.of(), Map.of());

    public PublishedNeighbours {
        shifts = List.copyOf(shifts);
        covered = Map.copyOf(covered);
    }

    /**
     * 다른 근무표의 근무 하나 — 그 근무표의 근무 시간대로 언제 시작해 끝나는지 안다. 계산이 이 근무표의 지난날 칸을 고정된 근무로 더할 때는
     * {@code rosterId}가 비어 있다.
     *
     * @param memberId 이 근무표의 근무 멤버 번호
     */
    public record Shift(UUID rosterId, UUID memberId, LocalDate date, ShiftType shift) {}

    public List<Shift> of(UUID memberId) {
        return shifts.stream()
                .filter(shift -> shift.memberId().equals(memberId))
                .toList();
    }

    public Set<LocalDate> coveredFor(UUID memberId) {
        return covered.getOrDefault(memberId, Set.of());
    }

    /**
     * 저장소가 읽은 그대로의 이웃 — 사람이 회원 번호다(다른 근무표의 근무 멤버 번호는 이 근무표에서 뜻이 없다).
     *
     * @param covered 회원마다 다른 게시된 근무표가 덮는 날
     */
    public record Accounts(List<AccountShift> shifts, Map<UUID, Set<LocalDate>> covered) {

        public static final Accounts NONE = new Accounts(List.of(), Map.of());

        public Accounts {
            shifts = List.copyOf(shifts);
            covered = Map.copyOf(covered);
        }

        /** 이 근무표의 멤버로 옮긴다. 이 근무표의 회원 멤버가 아닌 사람의 근무는 버린다. */
        public PublishedNeighbours forMembers(Collection<RosterMember> members) {
            Map<UUID, UUID> memberOfAccount = new HashMap<>();
            members.stream()
                    .filter(member -> !member.guest())
                    .forEach(member -> memberOfAccount.put(member.accountId(), member.memberId()));
            List<Shift> mapped = shifts.stream()
                    .flatMap(shift -> Optional.ofNullable(memberOfAccount.get(shift.userId()))
                            .map(memberId -> new Shift(shift.rosterId(), memberId, shift.date(), shift.shift()))
                            .stream())
                    .toList();
            Map<UUID, Set<LocalDate>> coveredByMember = new HashMap<>();
            covered.forEach((userId, dates) -> {
                UUID memberId = memberOfAccount.get(userId);
                if (memberId != null) {
                    coveredByMember.put(memberId, dates);
                }
            });
            return new PublishedNeighbours(mapped, coveredByMember);
        }
    }

    /** 다른 근무표의 근무 하나, 회원 번호로. */
    public record AccountShift(UUID rosterId, UUID userId, LocalDate date, ShiftType shift) {}
}
