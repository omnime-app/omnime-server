package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.ListHolidays;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.BlockedTargetLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 기간 안의 공휴일과 가져온 일정을 모은다. 공휴일·일정·연동 셋을 함께 아는 곳이 {@code app:api}뿐이라 여기에 둔다.
 *
 * <p><b>공휴일은 한국 것만 본다.</b> 달력이 그리는 공휴일이 그것뿐이다. 날은 기간의 오프셋으로 자른다 — 요청의
 * 기간은 해석이 사용자 시간대로 이미 풀어 둔 것이다.
 *
 * <p>가져온 일정의 출처 이름은 연동 목록의 표시 이름이다("네이버 예약"). 목록에 없는 출처면 키를 그대로 싣는다.
 */
@RequiredArgsConstructor
final class CalendarBlockedTargetLookup implements BlockedTargetLookup {

    /** 공휴일 표가 답하는 해의 범위. 밖이면 묻지 않는다. */
    private static final int MIN_YEAR = 1900;

    private static final int MAX_YEAR = 2100;

    private final ListHolidays holidays;
    private final ScheduleRepository schedules;
    private final IntegrationProviderRepository providers;

    @Override
    public List<BlockedMatch> within(UUID userId, OffsetDateTime from, OffsetDateTime to) {
        if (from == null || to == null || !to.isAfter(from)) {
            return List.of();
        }
        List<BlockedMatch> found = new ArrayList<>(holidaysWithin(from, to));
        Map<String, String> providerNames = new HashMap<>();
        schedules.findOverlapping(userId, from, to).stream()
                .filter(Schedule::isReadOnly)
                .forEach(schedule -> found.add(BlockedMatch.imported(
                        schedule.title(), providerNames.computeIfAbsent(providerKeyOf(schedule), this::nameOf))));
        return found;
    }

    private List<BlockedMatch> holidaysWithin(OffsetDateTime from, OffsetDateTime to) {
        LocalDate first = from.toLocalDate();
        // 기간 끝은 열린 쪽이다. 자정에 끝나면 그 날은 들지 않는다.
        LocalDate last = to.minusNanos(1).atZoneSameInstant(from.getOffset()).toLocalDate();
        List<BlockedMatch> found = new ArrayList<>();
        for (int year = Math.max(first.getYear(), MIN_YEAR); year <= Math.min(last.getYear(), MAX_YEAR); year++) {
            for (Holiday holiday : holidays.of(year).holidays()) {
                if (!holiday.date().isBefore(first) && !holiday.date().isAfter(last)) {
                    found.add(BlockedMatch.holiday(holiday.name()));
                }
            }
        }
        return found;
    }

    private static String providerKeyOf(Schedule schedule) {
        return schedule.origin() == null || schedule.origin().platform() == null
                ? ""
                : schedule.origin().platform();
    }

    private String nameOf(String providerKey) {
        if (providerKey.isEmpty()) {
            return null;
        }
        return providers
                .findByKey(providerKey)
                .map(IntegrationProvider::displayName)
                .orElse(providerKey);
    }
}
