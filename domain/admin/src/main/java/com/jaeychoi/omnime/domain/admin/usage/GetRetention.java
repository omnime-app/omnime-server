package com.jaeychoi.omnime.domain.admin.usage;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 가입 주 코호트 리텐션. 요청한 시작을 그 주 월요일(UTC)로 당긴다 — 주 중간에서 자르면 첫 코호트만
 * 사람 수가 작아져 비율이 흔들린다.
 */
@RequiredArgsConstructor
public class GetRetention {

    private final UsageMetricsRepository metrics;
    private final Clock clock;

    public Retention of(MetricWindow window, boolean excludeTestUsers) {
        LocalDate monday = LocalDate.ofInstant(window.from(), ZoneOffset.UTC)
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Instant signupFrom = monday.atStartOfDay(ZoneOffset.UTC).toInstant();
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        return new Retention(
                signupFrom, window.to(), metrics.retentionCohorts(signupFrom, window.to(), today, excludeTestUsers));
    }
}
