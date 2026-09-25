package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;
import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.ResolveUserPlan;
import com.jaeychoi.omnime.domain.integration.poll.IntegrationPollCadence;

import lombok.RequiredArgsConstructor;

/**
 * 고른 방을 다시 읽는 간격을 요금제에서 읽는다. 무료는 2시간, 구독은 30분({@code application-plan.yml}).
 *
 * <p>요금제 판정은 {@link ResolveUserPlan} 한 곳을 지난다. 방을 읽을 때마다 묻지 않고 <b>다 읽은 뒤 다음 차례를
 * 정할 때 한 번</b> 묻는다 — 그래서 요금제가 바뀌면 다음 차례부터 따라간다.
 */
@RequiredArgsConstructor
public class PlanIntegrationPollCadence implements IntegrationPollCadence {

    private final ResolveUserPlan plans;

    @Override
    public Duration intervalFor(UUID userId) {
        return plans.of(userId).limits().integrationPollInterval();
    }
}
