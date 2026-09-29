package com.jaeychoi.omnime.domain.admin.usage;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

class UsageUseCasesTest {

    private final List<Object> asked = new ArrayList<>();

    @Test
    @DisplayName("사용량은 반쯤 열린 기간을 UTC 날짜로 바꾼다 — 자정에 끝나면 그 날은 들어가지 않는다")
    void usageTurnsTheHalfOpenWindowIntoUtcDays() {
        new GetUsage(recordingRepository())
                .of(
                        new MetricWindow(Instant.parse("2026-09-10T15:00:00Z"), Instant.parse("2026-09-17T00:00:00Z")),
                        true);

        assertThat(asked).containsExactly(LocalDate.parse("2026-09-10"), LocalDate.parse("2026-09-16"));
    }

    @Test
    @DisplayName("리텐션은 시작을 그 주 월요일로 당기고 오늘을 UTC로 정한다")
    void retentionStartsOnTheMondayOfTheFirstWeek() {
        Retention retention = new GetRetention(
                        recordingRepository(), Clock.fixed(Instant.parse("2026-09-17T23:30:00Z"), ZoneOffset.UTC))
                .of(
                        new MetricWindow(Instant.parse("2026-09-03T12:00:00Z"), Instant.parse("2026-09-17T00:00:00Z")),
                        false);

        assertThat(retention.signupFrom()).isEqualTo(Instant.parse("2026-08-31T00:00:00Z"));
        assertThat(asked).containsExactly(LocalDate.parse("2026-09-17"));
    }

    @Test
    @DisplayName("비율은 대상이 0이면 0이고, WAU/MAU도 MAU가 0이면 0이다")
    void ratiosAreZeroWhenTheDenominatorIsZero() {
        assertThat(RetentionCohort.Point.of(0, 0).rate()).isZero();
        assertThat(RetentionCohort.Point.of(4, 1).rate()).isEqualTo(0.25);
        assertThat(ActiveUsersDay.of(LocalDate.parse("2026-09-17"), 0, 0, 0, 0).wauOverMau())
                .isZero();
        assertThat(ActiveVersusEngaged.of(10, 4).engagedRate()).isEqualTo(0.4);
    }

    private UsageMetricsRepository recordingRepository() {
        return new UsageMetricsRepository() {
            @Override
            public List<ActiveUsersDay> activeUsersByDay(
                    LocalDate firstDay, LocalDate lastDay, boolean excludeTestUsers) {
                asked.add(firstDay);
                asked.add(lastDay);
                return List.of();
            }

            @Override
            public ActiveVersusEngaged activeVersusEngaged(
                    LocalDate firstDay, LocalDate lastDay, boolean excludeTestUsers) {
                return ActiveVersusEngaged.of(0, 0);
            }

            @Override
            public List<RetentionCohort> retentionCohorts(
                    Instant signupFrom, Instant signupTo, LocalDate today, boolean excludeTestUsers) {
                asked.add(today);
                return List.of();
            }
        };
    }
}
