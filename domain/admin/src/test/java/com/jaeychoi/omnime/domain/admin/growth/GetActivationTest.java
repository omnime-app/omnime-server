package com.jaeychoi.omnime.domain.admin.growth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

class GetActivationTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-09-01T00:00:00Z"), Instant.parse("2026-09-15T00:00:00Z"));
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-20T00:00:00Z"), ZoneOffset.UTC);

    @Test
    @DisplayName("온보딩 비율은 가입 대비, 7일 단계 비율은 7일이 지난 사람 안에서 앞 단계 대비다")
    void ratesUseSignupsThenMaturedUsers() {
        Activation activation = new GetActivation(
                        (window, followUp, now, filter) -> new ActivationRepository.Counts(10, 8, 6, 5, 4, 4, 2), CLOCK)
                .of(WINDOW, EventFilter.none());

        assertThat(activation.onboardingCompletedRate()).contains(0.6);
        assertThat(activation.firstRequest7dRate()).contains(0.5);
        assertThat(activation.firstRegistration7dRate()).contains(0.5);
        assertThat(activation.maturedFirstRequest7d()).isEqualTo(4);
        assertThat(activation.maturedFirstRegistration7d()).isEqualTo(2);
    }

    @Test
    @DisplayName("분모가 0이면 비율은 비어 있다")
    void ratesAreEmptyWithoutADenominator() {
        Activation activation = new GetActivation(
                        (window, followUp, now, filter) -> new ActivationRepository.Counts(3, 0, 1, 1, 0, 0, 0), CLOCK)
                .of(WINDOW, EventFilter.none());

        assertThat(activation.onboardingCompletedRate()).contains(1d / 3);
        assertThat(activation.firstRequest7dRate()).isEqualTo(Optional.empty());
        assertThat(activation.firstRegistration7dRate()).isEqualTo(Optional.empty());
    }
}
