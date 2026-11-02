package com.jaeychoi.omnime.infrastructure.persistence.admin.snapshot;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.SqlProvider;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsQueueReadings;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshot;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsTrend;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 상태판의 DB 조회를 실제 스키마에 걸어 본다. 도는지, 그리고 <b>조회마다 색인을 탈 수 있는지</b>를 본다 — 순차 훑기를 끈 채 실행 계획에
 * {@code Seq Scan}이 남으면 그 조건을 받치는 색인이 없다는 뜻이다(끄더라도 다른 길이 없으면 플래너는 훑는다).
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class OpsSnapshotQueriesTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    private OpsQueueReadings.Cutoffs cutoffs() {
        return new OpsQueueReadings.Cutoffs(NOW, NOW.minus(Duration.ofMinutes(10)), NOW.minus(Duration.ofMinutes(10)));
    }

    @Test
    @DisplayName("빈 스키마에서 모든 큐 조회가 돌고, 개수는 0·시각은 비어 있다")
    void readsAnEmptySchema() {
        OpsSnapshot.DatabaseReadings readings = new JdbcOpsQueueReadings(jdbc).read(cutoffs());

        assertThat(readings.interpretationJobs().pending()).isZero();
        assertThat(readings.interpretationJobs().oldestPendingQueuedAt()).isNull();
        assertThat(readings.rosterSolveRuns().queued()).isZero();
        assertThat(readings.supportCases().triaging()).isZero();
        assertThat(readings.marketingPush().claimed()).isZero();
        assertThat(readings.pollRooms().due()).isZero();
        assertThat(readings.calendarConnections().serverConnected()).isZero();
        assertThat(readings.pendingActions().pending()).isZero();
        assertThat(readings.integrationDisconnects().requested()).isZero();
    }

    @Test
    @DisplayName("큐 조회는 전부 색인으로 닿는다 — 순차 훑기를 꺼도 Seq Scan이 남지 않는다")
    void everyQueueQueryCanUseAnIndex() {
        RecordingJdbcTemplate recording = new RecordingJdbcTemplate(dataSource);
        new JdbcOpsQueueReadings(recording).read(cutoffs());
        assertThat(recording.statements).hasSize(8);

        jdbc.execute("SET LOCAL enable_seqscan = off");
        for (String sql : recording.statements) {
            String plan = String.join("\n", jdbc.queryForList("EXPLAIN " + sql.replace("?", "now()"), String.class));

            assertThat(plan).as(sql).doesNotContain("Seq Scan");
        }
    }

    @Test
    @DisplayName("추세는 15분 칸마다 값 이름별 최댓값이고, 보관이 지난 줄은 지워진다")
    void foldsHistoryIntoFifteenMinutePeaks() {
        JdbcOpsSnapshotHistory history = new JdbcOpsSnapshotHistory(jdbc, new ObjectMapper());
        Instant bucket = Instant.parse("2026-11-02T02:30:00Z");
        history.append(bucket.plusSeconds(10), Map.of("interpretationJobs.pending", 3L, "pollRooms.due", 1L));
        history.append(bucket.plusSeconds(40), Map.of("interpretationJobs.pending", 7L));
        history.append(bucket.plus(Duration.ofMinutes(15)), Map.of("interpretationJobs.pending", 2L));
        history.append(NOW.minus(Duration.ofDays(8)), Map.of("interpretationJobs.pending", 99L));

        List<OpsTrend.TrendBucket> peaks = history.peaks(NOW.minus(Duration.ofDays(1)), NOW, Duration.ofMinutes(15));

        assertThat(peaks).hasSize(2);
        assertThat(peaks.get(0).start()).isEqualTo(bucket);
        assertThat(peaks.get(0).peaks())
                .containsExactlyInAnyOrderEntriesOf(Map.of("interpretationJobs.pending", 7L, "pollRooms.due", 1L));
        assertThat(peaks.get(1).peaks()).containsEntry("interpretationJobs.pending", 2L);

        assertThat(history.purgeBefore(NOW.minus(Duration.ofDays(7)))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ops_snapshots", Long.class))
                .isEqualTo(3L);
    }

    @Test
    @DisplayName("열린 해석 잡·근무표 계산이 세어지고 가장 오래 기다린 시각이 나온다")
    void countsOpenRows() {
        UUID userId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, nickname, timezone, created_at) VALUES (?, ?, 'Asia/Seoul', now())",
                userId,
                "상태판-" + userId);
        Instant queuedAt = NOW.minus(Duration.ofMinutes(3));
        jdbc.update(
                "INSERT INTO interpretation_jobs (id, user_id, input_source, status, created_at, queued_at)"
                        + " VALUES (?, ?, 'TEXT', 'PENDING', ?, ?)",
                UUID.randomUUID(),
                userId,
                Timestamp.from(queuedAt),
                Timestamp.from(queuedAt));

        OpsSnapshot.DatabaseReadings readings = new JdbcOpsQueueReadings(jdbc).read(cutoffs());

        assertThat(readings.interpretationJobs().pending()).isEqualTo(1);
        assertThat(readings.interpretationJobs().oldestPendingQueuedAt()).isEqualTo(queuedAt);
    }

    /** 보낸 SQL을 적어 두는 JdbcTemplate. 이름 붙은 매개변수는 {@code ?}로 바뀐 채 적힌다. */
    private static final class RecordingJdbcTemplate extends JdbcTemplate {

        private final List<String> statements = new ArrayList<>();

        RecordingJdbcTemplate(DataSource dataSource) {
            super(dataSource);
        }

        @Override
        public <T> T query(PreparedStatementCreator psc, ResultSetExtractor<T> rse) throws DataAccessException {
            if (psc instanceof SqlProvider provider) {
                statements.add(provider.getSql());
            }
            return super.query(psc, rse);
        }
    }
}
