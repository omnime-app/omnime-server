package com.jaeychoi.omnime.domain.admin.metrics;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 지표를 세는 기간. 서버가 "오늘"을 정하지 않는다 — 운영자의 시간대는 서버 시간대와 다를 수 있고,
 * 자정 근처에서 하루가 어긋나면 어제 숫자와 오늘 숫자를 맞바꿔 읽는다. 경계는 콘솔이 정해 보낸다.
 *
 * <p>직전 구간은 같은 길이만큼 뒤로 민 것이다. 델타를 보여 주려면 비교 대상이 있어야 하는데,
 * 그것을 클라이언트가 따로 요청하면 두 번의 왕복 사이에 기준이 어긋난다.
 */
public record MetricWindow(Instant from, Instant to) {

    private static final Duration MAX_SPAN = Duration.ofDays(92);

    public MetricWindow {
        if (from == null || to == null) {
            throw new InvalidMetricWindowException("from and to are required");
        }
        if (!from.isBefore(to)) {
            throw new InvalidMetricWindowException("from must be before to");
        }
        if (Duration.between(from, to).compareTo(MAX_SPAN) > 0) {
            throw new InvalidMetricWindowException("window must not exceed " + MAX_SPAN.toDays() + " days");
        }
    }

    public static MetricWindow lastDay(Instant now) {
        return new MetricWindow(now.minus(Duration.ofDays(1)), now);
    }

    public Duration span() {
        return Duration.between(from, to);
    }

    /**
     * 기간이 걸친 UTC 날짜들, 오래된 것부터. 끝 시각은 들지 않으므로 자정에 끝나는 기간에 다음 날이 붙지 않는다. 하루 단위
     * 계열이 빈 날을 0으로 채울 때 쓴다 — 빠진 날이 있으면 화면의 선이 그날을 건너뛰어 이어진다.
     */
    public List<LocalDate> utcDays() {
        LocalDate first = LocalDate.ofInstant(from, ZoneOffset.UTC);
        LocalDate last = LocalDate.ofInstant(to.minusNanos(1), ZoneOffset.UTC);
        return first.datesUntil(last.plusDays(1)).toList();
    }

    /** 같은 길이만큼 뒤로 민 구간. */
    public MetricWindow previous() {
        Duration span = span();
        return new MetricWindow(from.minus(span), from);
    }

    /** 기간 요청이 규칙을 벗어났다. HTTP 400으로 매핑된다. */
    public static class InvalidMetricWindowException extends DomainException {

        public InvalidMetricWindowException(String message) {
            super(message);
        }
    }
}
