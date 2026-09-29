package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.activity.ActivityTimelineRepository;
import com.jaeychoi.omnime.domain.admin.feature.ServerFeature;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationCounting;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 운영 지표 질의를 <b>실제 Postgres에</b> 걸어 본다.
 *
 * <p>이 질의들은 손으로 쓴 SQL이고 JPA가 검증해 주지 않는다. 컬럼 이름 하나가 틀리거나
 * {@code FILTER}·{@code percentile_cont} 문법이 어긋나면 컴파일은 통과하고 <b>운영에서 화면을 열 때</b>
 * 처음 터진다. 빈 스키마에서 전부 한 번씩 돌려 보는 것만으로 그 종류의 결함이 전부 걸린다.
 *
 * <p>값이 아니라 <b>도는지</b>를 본다. 값은 데이터에 따라 달라지지만 문법과 컬럼은 스키마가 정한다.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class AdminMetricsQueryTest {

    private static final Instant NOW = Instant.parse("2026-09-02T12:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private final MetricWindow window = new MetricWindow(NOW.minus(Duration.ofDays(1)), NOW);

    @Test
    @DisplayName("요약 질의가 전부 실제 스키마에서 돈다")
    void overviewQueriesRun() {
        JdbcOverviewMetricsRepository metrics = new JdbcOverviewMetricsRepository(jdbc);

        assertThatCode(() -> {
                    metrics.countSignups(window);
                    metrics.countSchedulesCreated(window);
                    metrics.countJobsByStatus(window);
                    metrics.countPendingOlderThan(NOW);
                    metrics.countRunningStartedBefore(NOW);
                    metrics.countOpenInquiries();
                    metrics.countJobsByHour(window);
                })
                .doesNotThrowAnyException();

        // 빈 스키마에서는 0이어야 한다. NULL이 새어 나오면 화면이 "데이터 없음"이 아니라 깨진다.
        assertThat(metrics.countSignups(window)).isZero();
        assertThat(metrics.countOpenInquiries()).isZero();
    }

    @Test
    @DisplayName("해석 품질 질의가 전부 실제 스키마에서 돈다")
    void qualityQueriesRun() {
        JdbcInterpretationQualityRepository metrics = new JdbcInterpretationQualityRepository(jdbc);

        assertThatCode(() -> {
                    metrics.outcomesBySource(window);
                    metrics.confidenceHistogram(window);
                    metrics.reviewReasons(window);
                    metrics.outcomesByModel(window);
                    metrics.outcomesByKind(window);
                })
                .doesNotThrowAnyException();

        // 행이 없을 때 백분위와 비율이 NULL로 나오면 응답 매핑에서 NPE가 난다. COALESCE가 그 자리다.
        assertThat(metrics.latency(window).p95Seconds()).isZero();
        assertThat(metrics.retryRate(window)).isZero();
        assertThat(metrics.truncatedRate(window)).isZero();
    }

    @Test
    @DisplayName("선별 질의가 전부 실제 스키마에서 돈다")
    void screeningQueriesRun() {
        JdbcScreeningMetricsRepository metrics = new JdbcScreeningMetricsRepository(jdbc);

        assertThatCode(() -> {
                    metrics.countsByStatus(window);
                    metrics.scoreHistogram(window);
                    metrics.countsByEmbeddingModel(window);
                })
                .doesNotThrowAnyException();

        assertThat(metrics.wastedRate(window)).isZero();
    }

    /** 새 어드민의 질의는 CTE·재귀·FILTER를 겹쳐 쓴다. 빈 스키마에서 전부 한 번씩 돌려 컬럼과 문법을 잡는다. */
    @Test
    @DisplayName("새 어드민 질의가 전부 실제 스키마에서 돈다")
    void newAdminQueriesRun() {
        JdbcRegistrationMetricsRepository registrations = new JdbcRegistrationMetricsRepository(jdbc);
        JdbcHomeMetricsRepository home = new JdbcHomeMetricsRepository(jdbc);
        JdbcAiCostRepository costs = new JdbcAiCostRepository(jdbc);
        JdbcActivationRepository activations = new JdbcActivationRepository(jdbc);
        JdbcFeatureUsageRepository features = new JdbcFeatureUsageRepository(jdbc);
        JdbcActivityTimelineRepository timeline = new JdbcActivityTimelineRepository(jdbc);
        EventFilter filter = EventFilter.of("1.10.0", null, "phone", true);

        assertThatCode(() -> {
                    for (RegistrationCounting counting : RegistrationCounting.values()) {
                        registrations.aiFunnel(window, counting, Optional.empty(), filter);
                        registrations.aiFunnel(window, counting, Optional.of("widget"), filter);
                        registrations.entries(window, counting, filter);
                    }
                    registrations.sources(window, true);
                    registrations.outcomes(window, true);
                    registrations.manualSchedules("saved", window, true);
                    home.countSignups(window, true);
                    home.countActiveUsers(window, true);
                    home.userRequests(window, true);
                    home.proposals(window, true);
                    home.byHour(window, true);
                    costs.totals(window, true);
                    costs.daily(window, true);
                    costs.byPromptModel(window, true);
                    costs.usersAtLeast(window, BigDecimal.ZERO, true);
                    costs.countRequests(window, true);
                    costs.countActiveUsers(window, true);
                    activations.count(window, Duration.ofDays(7), NOW, filter);
                    for (ServerFeature feature : ServerFeature.values()) {
                        features.count(feature, window, true);
                    }
                    UUID nobody = UUID.randomUUID();
                    timeline.userExists(nobody);
                    timeline.findBefore(nobody, Optional.empty(), 20);
                    timeline.findBefore(
                            nobody, Optional.of(new ActivityTimelineRepository.Position(NOW, "q:" + nobody)), 20);
                })
                .doesNotThrowAnyException();

        assertThat(registrations.aiFunnel(window, RegistrationCounting.SESSION, Optional.empty(), filter))
                .extracting(FunnelStep::name)
                .containsExactly("visited", "requested", "found", "registered", "returned");
        assertThat(costs.totals(window, true).automaticUsd()).isEqualByComparingTo(BigDecimal.ZERO);
    }
}
