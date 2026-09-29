package com.jaeychoi.omnime.domain.admin.cost;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * AI 비용 집계. 금액은 장부 그대로 달러로 돌려준다 — 원으로 옮기는 환율은 설정 값이라 도메인이 한 번에 옮긴다. 비용이 비어 있는
 * 부름({@code cost_usd IS NULL})은 0으로 더한다. 기간은 부른 시각({@code called_at})이다.
 */
public interface AiCostRepository {

    Totals totals(MetricWindow window, boolean excludeTestUsers);

    /** 비용이 있는 UTC 날짜만. 빈 날은 도메인이 채운다. */
    List<DailyUsd> daily(MetricWindow window, boolean excludeTestUsers);

    List<PromptModelUsd> byPromptModel(MetricWindow window, boolean excludeTestUsers);

    /** 기간 안 비용 합이 {@code minimumUsd} 이상인 사람. */
    List<UserUsd> usersAtLeast(MetricWindow window, BigDecimal minimumUsd, boolean excludeTestUsers);

    /** 기간 안에 만들어진 해석 잡 수(모든 출처, 다시 보내기 포함). */
    long countRequests(MetricWindow window, boolean excludeTestUsers);

    /** 기간이 걸친 UTC 날짜들의 활성 사용자 수({@code user_daily_activity}). */
    long countActiveUsers(MetricWindow window, boolean excludeTestUsers);

    record Totals(BigDecimal userInitiatedUsd, BigDecimal automaticUsd, long calls, long unpricedCalls) {}

    record DailyUsd(LocalDate date, BigDecimal usd) {}

    record PromptModelUsd(String prompt, String model, long calls, BigDecimal usd) {}

    record UserUsd(UUID userId, BigDecimal usd) {}
}
