package com.jaeychoi.omnime.infrastructure.persistence.interpretation.earlier;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversationRepository;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItem;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItemKind;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 요청마다 모델이 본 앞 턴의 번호 표가 마이그레이션한 실제 표에 그대로 남고 읽히는지 — 번호(사이가 빈 것도)·종류·id의 차례. 다시 남기면
 * 같은 행을 고치고, 요청이 지워지면 함께 지워진다. 제목은 남기지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class EarlierConversationPersistenceTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private InterpretationJobEarlierJpaRepository jpa;

    @Autowired
    private JdbcTemplate jdbc;

    private EarlierConversationRepository earlier;
    private UUID userId;

    @BeforeEach
    void setUp() {
        earlier = new JpaEarlierConversationRepository(jpa);
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "t" + userId);
    }

    @Test
    void keepsTheNumberTableInOrderWithIdsOnly() {
        UUID jobId = job();
        List<EarlierItem> table = List.of(
                new EarlierItem(3, EarlierItemKind.PROPOSAL, UUID.randomUUID()),
                new EarlierItem(1, EarlierItemKind.SCHEDULE, UUID.randomUUID()),
                new EarlierItem(4, EarlierItemKind.SCHEDULE, UUID.randomUUID()));

        earlier.save(jobId, table);
        jpa.flush();

        assertThat(earlier.findByJobId(jobId)).isEqualTo(table);
        assertThat(earlier.findByJobId(UUID.randomUUID())).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT items FROM interpretation_job_earlier WHERE job_id = ?", String.class, jobId))
                .contains("\"number\":3", "\"kind\":\"PROPOSAL\"");
    }

    /** 실패해 다시 돈 시도는 다시 그린 표로 같은 행을 고친다. */
    @Test
    void replacesTheTableOfTheSameRequest() {
        UUID jobId = job();
        earlier.save(jobId, List.of(new EarlierItem(1, EarlierItemKind.SCHEDULE, UUID.randomUUID())));
        jpa.flush();
        List<EarlierItem> redrawn = List.of(new EarlierItem(2, EarlierItemKind.PROPOSAL, UUID.randomUUID()));
        earlier.save(jobId, redrawn);
        jpa.flush();

        assertThat(earlier.findByJobId(jobId)).isEqualTo(redrawn);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM interpretation_job_earlier", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void goesAwayWithItsRequest() {
        UUID jobId = job();
        earlier.save(jobId, List.of(new EarlierItem(1, EarlierItemKind.SCHEDULE, UUID.randomUUID())));
        jpa.flush();

        jdbc.update("DELETE FROM interpretation_jobs WHERE id = ?", jobId);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM interpretation_job_earlier WHERE job_id = ?", Integer.class, jobId))
                .isZero();
    }

    private UUID job() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO interpretation_jobs (id, user_id, input_source, status, created_at)
                VALUES (?, ?, 'text', 'RUNNING', ?)
                """,
                id,
                userId,
                Timestamp.from(Instant.parse("2026-09-28T03:00:00Z")));
        return id;
    }
}
