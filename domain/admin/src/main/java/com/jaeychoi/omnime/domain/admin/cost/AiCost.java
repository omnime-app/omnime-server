package com.jaeychoi.omnime.domain.admin.cost;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * AI › 비용 한 묶음. 원천은 사용량 장부({@code ai_usage_records}) 하나다. 금액은 원 정수이고, 단위당 값({@code ...PerXKrw})만
 * 소수 한 자리까지 준다 — 요청 하나의 비용은 1~2원이라 정수로 자르면 읽을 것이 없다.
 *
 * <ul>
 *   <li>{@code totalKrw} — 기간 안 모든 부름의 비용. {@code calls}는 부름 수, {@code unpricedCalls}는 제공자가 비용을 알려 주지
 *       않아 0으로 센 부름 수다.
 *   <li>{@code requests} — 기간 안의 해석 요청 수(사용자가 보낸 것과 메신저 자동 모두, 다시 보내기 포함 — 부름을 만든 잡 전부).
 *       {@code costPerRequestKrw = totalKrw / requests}.
 *   <li>{@code activeUsers} — 기간 안 활성 사용자(인증된 API 요청, {@code user_daily_activity}의 UTC 날짜).
 *       {@code costPerActiveUserKrw = totalKrw / activeUsers}.
 *   <li>{@code userInitiatedKrw}·{@code automaticKrw} — 사람이 누른 요청의 비용과 사람이 누르지 않은 메신저 자동 분석의 비용
 *       ({@code ai_usage_records.automatic}). {@code ...Share}는 합계에 대한 비율이다.
 *   <li>{@code usersOverBudget} — 기간 안 비용이 그 사람 요금제의 한 달 예산 이상인 사람. 예산은 한 달 단위라 기간을 한 달로 줄 때
 *       뜻이 맞는다.
 *   <li>{@code assumedRevenueKrw}·{@code revenueShareLimit}·{@code costLineKrw}·{@code revenueShare} — Plus 가정 매출, 넘지
 *       않게 잡은 비율(13%), 그 선(원), 합계 ÷ 가정 매출. 가정 매출을 정하지 않았으면(0) {@code revenueShare}가 비어 있다.
 *   <li>{@code daily} — UTC 날마다의 비용과 쌓인 비용. 비용이 없는 날도 0으로 자리를 지킨다.
 *   <li>{@code byPromptModel} — 지시문 판 × 모델별 부름 수와 비용.
 * </ul>
 *
 * <p>시험 계정 빼기는 전부에 걸린다. 앱 버전·기기 필터는 걸지 않는다 — 장부에 앱 버전이 없다.
 */
public record AiCost(
        MetricWindow window,
        boolean excludeTestUsers,
        BigDecimal krwPerUsd,
        long totalKrw,
        long calls,
        long unpricedCalls,
        long requests,
        double costPerRequestKrw,
        long activeUsers,
        double costPerActiveUserKrw,
        long userInitiatedKrw,
        long automaticKrw,
        double userInitiatedShare,
        double automaticShare,
        long usersOverBudget,
        long assumedRevenueKrw,
        double revenueShareLimit,
        long costLineKrw,
        Optional<Double> revenueShare,
        List<DailyCost> daily,
        List<PromptModelCost> byPromptModel) {}
