package com.jaeychoi.omnime.domain.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MetricWindowTest {

    private static final Instant NOW = Instant.parse("2026-09-02T12:00:00Z");

    @Test
    @DisplayName("직전 구간은 같은 길이만큼 뒤로 민 것이고, 두 구간이 서로 겹치지 않는다")
    void previousWindowAbutsWithoutOverlap() {
        MetricWindow window = new MetricWindow(NOW.minus(Duration.ofHours(6)), NOW);

        MetricWindow previous = window.previous();

        assertThat(previous.to()).isEqualTo(window.from());
        assertThat(previous.span()).isEqualTo(window.span());
    }

    @Test
    @DisplayName("기간의 UTC 날짜는 끝 시각을 넣지 않는다 — 자정에 끝나면 다음 날이 붙지 않는다")
    void utcDaysExcludeTheEndInstant() {
        assertThat(new MetricWindow(Instant.parse("2026-10-01T15:00:00Z"), Instant.parse("2026-10-03T00:00:00Z"))
                        .utcDays())
                .containsExactly(LocalDate.parse("2026-10-01"), LocalDate.parse("2026-10-02"));
    }

    @Test
    @DisplayName("기본 구간은 최근 24시간이다")
    void defaultsToTheLastDay() {
        assertThat(MetricWindow.lastDay(NOW).span()).isEqualTo(Duration.ofDays(1));
    }

    @Test
    @DisplayName("뒤집힌 기간과 길이가 0인 기간을 거절한다")
    void rejectsInvertedAndEmptyWindows() {
        assertThatThrownBy(() -> new MetricWindow(NOW, NOW.minusSeconds(1)))
                .isInstanceOf(MetricWindow.InvalidMetricWindowException.class);
        assertThatThrownBy(() -> new MetricWindow(NOW, NOW))
                .isInstanceOf(MetricWindow.InvalidMetricWindowException.class);
    }

    @Test
    @DisplayName("상한을 넘는 기간을 거절한다 — 열어 두면 한 번의 조회가 전체 이력을 훑는다")
    void rejectsWindowsBeyondTheCap() {
        assertThatThrownBy(() -> new MetricWindow(NOW.minus(Duration.ofDays(93)), NOW))
                .isInstanceOf(MetricWindow.InvalidMetricWindowException.class);
    }
}
