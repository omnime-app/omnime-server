package com.jaeychoi.omnime.infrastructure.persistence.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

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
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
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
}
