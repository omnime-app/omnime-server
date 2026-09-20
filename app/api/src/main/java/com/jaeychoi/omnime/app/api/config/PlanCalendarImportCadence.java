package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;
import java.util.Arrays;
import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.PlanCatalog;
import com.jaeychoi.omnime.domain.billing.PlanId;
import com.jaeychoi.omnime.domain.billing.ResolveUserPlan;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarImportCadence;

import lombok.RequiredArgsConstructor;

/**
 * 가져오기 주기를 요금제에서 읽는다. 무료는 뜸하게, 구독은 자주 부른다.
 *
 * <p>요금제 판정은 {@link ResolveUserPlan} 한 곳을 지난다 — 여기서 따로 세면 "화면은 Plus라는데 가져오기는
 * 무료처럼 돈다"가 난다. 한 회차에 고른 계정마다 한 번씩 묻는데, 후보가 배치 상한으로 묶여 있어 회차당
 * 질의 수도 그만큼이다. 계정이 늘어 이 값이 부담스러워지면 맞춘 시각과 함께 다음 차례를 적어 두고
 * 질의에서 바로 거르는 쪽으로 옮긴다.
 */
@RequiredArgsConstructor
public class PlanCalendarImportCadence implements CalendarImportCadence {

    private final ResolveUserPlan plans;
    private final PlanCatalog catalog;

    @Override
    public Duration intervalFor(UUID userId) {
        return plans.of(userId).limits().calendarImportInterval();
    }

    @Override
    public Duration shortestInterval() {
        return Arrays.stream(PlanId.values())
                .map(plan -> catalog.limitsOf(plan).calendarImportInterval())
                .min(Duration::compareTo)
                .orElseThrow();
    }
}
