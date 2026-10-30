package com.jaeychoi.omnime.domain.roster;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 근무표 경계(서버 설계 2절 "근무표 경계") — 같은 모임의 <b>게시된</b> 다른 근무표에서 같은 사람이 한 근무. 연속·휴식은 앞뒤 근무표로 이어
 * 세고, 한 달 야간은 그 달 전체, 한 주는 월~일 전체를 센다. 다듬는 중인 근무표는 세지 않는다.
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
     */
    public record Shift(UUID rosterId, UUID userId, LocalDate date, ShiftType shift) {}

    public List<Shift> of(UUID userId) {
        return shifts.stream().filter(shift -> shift.userId().equals(userId)).toList();
    }

    public Set<LocalDate> coveredFor(UUID userId) {
        return covered.getOrDefault(userId, Set.of());
    }
}
