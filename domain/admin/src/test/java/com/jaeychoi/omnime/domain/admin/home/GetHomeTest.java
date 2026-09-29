package com.jaeychoi.omnime.domain.admin.home;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.cost.AiCostRepository;
import com.jaeychoi.omnime.domain.admin.cost.CostAssumptions;
import com.jaeychoi.omnime.domain.admin.metrics.CountDelta;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.metrics.OverviewMetricsRepository;
import com.jaeychoi.omnime.domain.admin.registration.EntryConversion;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationCounting;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationMetricsRepository;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationOutcomes;
import com.jaeychoi.omnime.domain.admin.registration.RequestSourceOutcome;

class GetHomeTest {

    private static final Instant NOW = Instant.parse("2026-09-17T03:00:00Z");
    private static final MetricWindow TODAY =
            new MetricWindow(Instant.parse("2026-09-16T15:00:00Z"), Instant.parse("2026-09-17T15:00:00Z"));

    private final List<MetricWindow> costWindows = new ArrayList<>();

    @Test
    @DisplayName("한눈에는 직전 구간과 견주고, AI 퍼널은 한 번 쓸 때 기준 앞 네 단계다")
    void comparesWithThePreviousWindowAndShowsFourSessionSteps() {
        Home home = getHome().of(TODAY, null, EventFilter.none());

        assertThat(home.requests()).isEqualTo(new CountDelta(5, 5));
        assertThat(home.registrations()).isEqualTo(new CountDelta(3, 3));
        assertThat(home.registrationRate()).isEqualTo(0.75);
        assertThat(home.aiFunnel())
                .extracting(FunnelStep::name)
                .containsExactly("visited", "requested", "found", "registered");
        assertThat(home.stuckRunning()).isEqualTo(1);
        assertThat(home.overduePending()).isEqualTo(2);
        assertThat(home.openInquiries()).isEqualTo(3);
        assertThat(home.aiCost().costKrw()).isEqualTo(1400);
        assertThat(home.aiCost().revenueShare()).isEmpty();
    }

    @Test
    @DisplayName("이번 달은 주면 그대로, 주지 않으면 기간 끝이 든 UTC 달의 1일부터다")
    void monthStartsAtTheGivenInstantOrTheFirstOfTheUtcMonth() {
        getHome().of(TODAY, null, EventFilter.none());
        Instant kstMonth = Instant.parse("2026-08-31T15:00:00Z");
        getHome().of(TODAY, kstMonth, EventFilter.none());

        assertThat(costWindows)
                .extracting(MetricWindow::from)
                .containsExactly(Instant.parse("2026-09-01T00:00:00Z"), kstMonth);
        assertThat(GetHome.monthStartOf(Instant.parse("2026-10-01T00:00:00Z")))
                .as("끝이 1일 0시면 앞 달이다")
                .isEqualTo(Instant.parse("2026-09-01T00:00:00Z"));
    }

    private GetHome getHome() {
        HomeMetricsRepository home = new HomeMetricsRepository() {
            @Override
            public long countSignups(MetricWindow window, boolean excludeTestUsers) {
                return 1;
            }

            @Override
            public long countActiveUsers(MetricWindow window, boolean excludeTestUsers) {
                return 2;
            }

            @Override
            public Tally userRequests(MetricWindow window, boolean excludeTestUsers) {
                return new Tally(2, 5);
            }

            @Override
            public ProposalTally proposals(MetricWindow window, boolean excludeTestUsers) {
                return new ProposalTally(4, 3);
            }

            @Override
            public List<HourlyActivity> byHour(MetricWindow window, boolean excludeTestUsers) {
                return List.of();
            }
        };
        OverviewMetricsRepository overview = new OverviewMetricsRepository() {
            @Override
            public long countSignups(MetricWindow window) {
                return 0;
            }

            @Override
            public long countSchedulesCreated(MetricWindow window) {
                return 0;
            }

            @Override
            public List<LabelCount> countJobsByStatus(MetricWindow window) {
                return List.of();
            }

            @Override
            public long countPendingOlderThan(Instant threshold) {
                return 2;
            }

            @Override
            public long countRunningStartedBefore(Instant threshold) {
                return 1;
            }

            @Override
            public long countOpenInquiries() {
                return 3;
            }

            @Override
            public List<LabelCount> countJobsByHour(MetricWindow window) {
                return List.of();
            }
        };
        RegistrationMetricsRepository registrations = new RegistrationMetricsRepository() {
            @Override
            public List<FunnelStep> aiFunnel(
                    MetricWindow window, RegistrationCounting counting, Optional<String> entry, EventFilter filter) {
                assertThat(counting).isEqualTo(RegistrationCounting.SESSION);
                return List.of(
                        new FunnelStep("visited", 4, 4),
                        new FunnelStep("requested", 3, 3),
                        new FunnelStep("found", 2, 2),
                        new FunnelStep("registered", 1, 1),
                        new FunnelStep("returned", 1, 1));
            }

            @Override
            public List<EntryConversion> entries(
                    MetricWindow window, RegistrationCounting counting, EventFilter filter) {
                return List.of();
            }

            @Override
            public List<RequestSourceOutcome> sources(MetricWindow window, boolean excludeTestUsers) {
                return List.of();
            }

            @Override
            public RegistrationOutcomes outcomes(MetricWindow window, boolean excludeTestUsers) {
                return RegistrationOutcomes.none();
            }

            @Override
            public FunnelStep manualSchedules(String stepName, MetricWindow window, boolean excludeTestUsers) {
                return new FunnelStep(stepName, 0, 0);
            }
        };
        AiCostRepository costs = new AiCostRepository() {
            @Override
            public Totals totals(MetricWindow window, boolean excludeTestUsers) {
                costWindows.add(window);
                return new Totals(new BigDecimal("0.6"), new BigDecimal("0.4"), 2, 0);
            }

            @Override
            public List<DailyUsd> daily(MetricWindow window, boolean excludeTestUsers) {
                return List.of();
            }

            @Override
            public List<PromptModelUsd> byPromptModel(MetricWindow window, boolean excludeTestUsers) {
                return List.of();
            }

            @Override
            public List<UserUsd> usersAtLeast(MetricWindow window, BigDecimal minimumUsd, boolean excludeTestUsers) {
                return List.of();
            }

            @Override
            public long countRequests(MetricWindow window, boolean excludeTestUsers) {
                return 0;
            }

            @Override
            public long countActiveUsers(MetricWindow window, boolean excludeTestUsers) {
                return 0;
            }
        };
        return new GetHome(
                home,
                overview,
                registrations,
                costs,
                new CostAssumptions(new BigDecimal("1400"), 0, 0.13),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }
}
