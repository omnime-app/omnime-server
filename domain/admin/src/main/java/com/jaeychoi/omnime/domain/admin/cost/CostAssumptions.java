package com.jaeychoi.omnime.domain.admin.cost;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * 비용 화면이 기대는 설정 값 셋. 금액은 전부 원이다.
 *
 * <ul>
 *   <li>{@code krwPerUsd} — 달러→원 환율. 사용량 장부({@code ai_usage_records.cost_usd})는 달러로 적히고 화면은 원으로 본다.
 *       예산 계산과 같은 값({@code ai.budget.krw-per-usd})을 쓴다 — 둘이 다르면 "예산 선에 닿은 사람"이 예산과 어긋난다.
 *   <li>{@code assumedMonthlyRevenueKrw} — Plus 가정 매출(한 달, 원). 요금 × 사람 수로 운영자가 정해 두는 값이다
 *       ({@code admin.metrics.assumed-monthly-revenue-krw}, 2026-09-29 결정 Q4). 0이면 정하지 않은 것이라 비율을 내지 않는다.
 *   <li>{@code revenueShareLimit} — AI 비용이 넘지 않게 잡은 매출 비율(13%, {@code admin.metrics.ai-cost-share-limit}).
 * </ul>
 */
public record CostAssumptions(BigDecimal krwPerUsd, long assumedMonthlyRevenueKrw, double revenueShareLimit) {

    public CostAssumptions {
        if (krwPerUsd == null || krwPerUsd.signum() <= 0) {
            throw new IllegalArgumentException("krwPerUsd must be positive");
        }
        if (assumedMonthlyRevenueKrw < 0) {
            throw new IllegalArgumentException("assumedMonthlyRevenueKrw must not be negative");
        }
        if (revenueShareLimit <= 0 || revenueShareLimit > 1) {
            throw new IllegalArgumentException("revenueShareLimit must be in (0, 1]");
        }
    }

    /** 달러를 원(정수)으로. 반올림한다. */
    public long krw(BigDecimal usd) {
        return usd.multiply(krwPerUsd).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    /** 원을 달러로. 예산을 장부와 견줄 때 쓴다. 내림한다 — 예산 선에 닿았는지를 보수적으로(먼저 닿게) 본다. */
    public BigDecimal usd(long krw) {
        return BigDecimal.valueOf(krw).divide(krwPerUsd, 8, RoundingMode.DOWN);
    }

    /** 매출 비율 선(원). 가정 매출 × 비율, 반올림. */
    public long costLineKrw() {
        return Math.round(assumedMonthlyRevenueKrw * revenueShareLimit);
    }

    /** 가정 매출에 대한 비용의 비율. 가정 매출이 0이면 비어 있다. */
    public Optional<Double> revenueShare(long costKrw) {
        return assumedMonthlyRevenueKrw == 0
                ? Optional.empty()
                : Optional.of((double) costKrw / assumedMonthlyRevenueKrw);
    }
}
