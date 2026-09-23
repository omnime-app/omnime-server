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

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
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

    @Test
    @DisplayName("제출 실패율은 제출과 실패 이벤트를 합친 시도 중 실패의 비율이다")
    void submitFailureRateIsFailuresOverAttempts() {
        FunnelRepository events = new FunnelRepository() {
            @Override
            public List<FunnelStep> countSteps(
                    List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
                return List.of(new FunnelStep("import_submitted", 3, 3), new FunnelStep("import_submit_failed", 1, 1));
            }

            @Override
            public List<FunnelValueCount> breakDownBy(
                    String name, String propKey, MetricWindow window, EventFilter filter) {
                return List.of();
            }
        };

        ImportOutcomes outcomes = new GetImportOutcomes(recordingRepository(), events)
                .of(
                        new MetricWindow(Instant.parse("2026-09-10T00:00:00Z"), Instant.parse("2026-09-17T00:00:00Z")),
                        EventFilter.none());

        assertThat(outcomes.submitFailureRate()).isEqualTo(0.25);
    }

    @Test
    @DisplayName("탭 사용은 탭 조회를 화면 모양으로 쪼갠다")
    void tabUsageSplitsViewsByLayout() {
        List<String> breakdowns = new ArrayList<>();
        FunnelRepository events = new FunnelRepository() {
            @Override
            public List<FunnelStep> countSteps(
                    List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
                return List.of();
            }

            @Override
            public List<FunnelValueCount> breakDownBy(
                    String name, String propKey, MetricWindow window, EventFilter filter) {
                breakdowns.add(name + "." + propKey);
                return List.of(new FunnelValueCount("wide", 1, 2));
            }
        };

        TabUsage usage = new GetTabUsage(recordingRepository(), events)
                .of(
                        new MetricWindow(Instant.parse("2026-09-10T00:00:00Z"), Instant.parse("2026-09-17T00:00:00Z")),
                        EventFilter.none());

        assertThat(breakdowns).containsExactly("tab_viewed.layout");
        assertThat(usage.layouts()).containsExactly(new FunnelValueCount("wide", 1, 2));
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

            @Override
            public List<TabStat> tabViews(MetricWindow window, EventFilter filter) {
                return List.of();
            }

            @Override
            public List<FunnelValueCount> firstTabsAfterForeground(MetricWindow window, EventFilter filter) {
                return List.of();
            }

            @Override
            public List<ImportSourceOutcome> importOutcomes(MetricWindow window, boolean excludeTestUsers) {
                return List.of();
            }

            @Override
            public List<SubmitFailure> submitFailures(MetricWindow window, EventFilter filter) {
                return List.of();
            }
        };
    }
}
