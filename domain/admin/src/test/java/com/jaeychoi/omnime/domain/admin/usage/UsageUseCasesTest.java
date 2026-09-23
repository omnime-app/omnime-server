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
    @DisplayName("제출 실패율은 실패 이벤트를 제출 이벤트로 나눈다 — 제출은 보내기 전에 남아 실패도 이미 들어 있다")
    void submitFailureRateIsFailuresOverSubmissions() {
        ImportOutcomes outcomes = importOutcomes(
                new FunnelStep("import_submitted", 4, 4),
                new FunnelStep("import_submit_failed", 1, 1),
                List.of(new FunnelValueCount("text", 4, 4)),
                List.of(new FunnelValueCount("text", 1, 1)));

        assertThat(outcomes.submitFailureRate()).isEqualTo(0.25);
    }

    @Test
    @DisplayName("다시 보내기의 실패는 짝이 되는 제출이 없어 실패율에서 빼고 따로 센다")
    void countsRetryFailuresSeparately() {
        ImportOutcomes outcomes = importOutcomes(
                new FunnelStep("import_submitted", 8, 10),
                new FunnelStep("import_submit_failed", 3, 5),
                List.of(new FunnelValueCount("camera", 5, 6), new FunnelValueCount("text", 3, 4)),
                List.of(
                        new FunnelValueCount("retry", 2, 3),
                        new FunnelValueCount("camera", 1, 1),
                        new FunnelValueCount("voice", 1, 1)));

        assertThat(outcomes.submitFailureRate()).as("다시 보내기를 뺀 실패 2건 / 제출 10건").isEqualTo(0.2);
        assertThat(outcomes.retryFailed()).isEqualTo(new FunnelValueCount("retry", 2, 3));
        assertThat(outcomes.failed().events()).as("실패 이벤트 전체는 그대로 둔다").isEqualTo(5);
        assertThat(outcomes.failureRateBySource())
                .containsExactly(
                        SourceFailureRate.of("camera", 6, 1),
                        SourceFailureRate.of("text", 4, 0),
                        SourceFailureRate.of("voice", 0, 1));
        assertThat(outcomes.failureRateBySource().get(0).failureRate()).isEqualTo(1d / 6);
        assertThat(outcomes.failureRateBySource().get(2).failureRate())
                .as("제출이 없는 출처의 비율은 0이고 수는 그대로 보인다")
                .isZero();
    }

    @Test
    @DisplayName("제출이 한 건도 없으면 실패율은 0이고 다시 보내기 실패도 0으로 자리를 지킨다")
    void submitFailureRateIsZeroWithoutSubmissions() {
        ImportOutcomes outcomes = importOutcomes(
                new FunnelStep("import_submitted", 0, 0),
                new FunnelStep("import_submit_failed", 0, 0),
                List.of(),
                List.of());

        assertThat(outcomes.submitFailureRate()).isZero();
        assertThat(outcomes.retryFailed()).isEqualTo(new FunnelValueCount("retry", 0, 0));
        assertThat(outcomes.failureRateBySource()).isEmpty();
    }

    private ImportOutcomes importOutcomes(
            FunnelStep submitted,
            FunnelStep failed,
            List<FunnelValueCount> submittedBySource,
            List<FunnelValueCount> failedBySource) {
        FunnelRepository events = new FunnelRepository() {
            @Override
            public List<FunnelStep> countSteps(
                    List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
                return List.of(submitted, failed);
            }

            @Override
            public List<FunnelValueCount> breakDownBy(
                    String name, String propKey, MetricWindow window, EventFilter filter) {
                assertThat(propKey).isEqualTo("source");
                return name.equals("import_submitted") ? submittedBySource : failedBySource;
            }
        };
        return new GetImportOutcomes(recordingRepository(), events)
                .of(
                        new MetricWindow(Instant.parse("2026-09-10T00:00:00Z"), Instant.parse("2026-09-17T00:00:00Z")),
                        EventFilter.none());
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
