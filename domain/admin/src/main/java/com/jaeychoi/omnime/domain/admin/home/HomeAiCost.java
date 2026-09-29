package com.jaeychoi.omnime.domain.admin.home;

import java.time.Instant;
import java.util.Optional;

/**
 * 한눈에의 이번 달 AI 비용. {@code monthFrom}부터 기간 끝까지의 비용(원)과 Plus 가정 매출, 넘지 않게 잡은 비율(13%)과 그 선,
 * 비용 ÷ 가정 매출. 가정 매출을 정하지 않았으면(0) {@code revenueShare}가 비어 있다. 자세한 것은 AI › 비용이 준다.
 */
public record HomeAiCost(
        Instant monthFrom,
        long costKrw,
        long assumedRevenueKrw,
        double revenueShareLimit,
        long costLineKrw,
        Optional<Double> revenueShare) {}
