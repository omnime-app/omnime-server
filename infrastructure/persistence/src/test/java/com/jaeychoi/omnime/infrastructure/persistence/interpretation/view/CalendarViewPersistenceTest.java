package com.jaeychoi.omnime.infrastructure.persistence.interpretation.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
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

import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewRepository;
import com.jaeychoi.omnime.domain.interpretation.view.ViewConditions;
import com.jaeychoi.omnime.domain.interpretation.view.ViewItem;
import com.jaeychoi.omnime.domain.interpretation.view.ViewKind;
import com.jaeychoi.omnime.domain.interpretation.view.ViewStatus;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 요청마다의 보기 답이 마이그레이션한 실제 표에 그대로 남고 읽히는지 — 조건 여섯 칸, 맞은 수, 줄의 차례와 회차 날짜. 사용자가 한 말인
 * {@code query}는 잠겨 있어야 하고, 다시 남기면 같은 행을 고치며, 요청이 지워지면 함께 지워진다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class CalendarViewPersistenceTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private InterpretationJobViewJpaRepository jpa;

    @Autowired
    private JdbcTemplate jdbc;

    private CalendarViewRepository views;
    private UUID userId;

    @BeforeEach
    void setUp() {
        views = new JpaCalendarViewRepository(jpa);
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "t" + userId);
    }

    @Test
    void keepsEveryConditionAndTheItemsInOrder() {
        UUID jobId = job();
        UUID dentist = UUID.randomUUID();
        UUID standup = UUID.randomUUID();
        CalendarViewAnswer answer = new CalendarViewAnswer(
                new ViewConditions(
                        LocalDate.of(2026, 10, 5),
                        LocalDate.of(2026, 10, 12),
                        List.of(ViewKind.TODO, ViewKind.ITINERARY),
                        "치과",
                        ViewStatus.OPEN,
                        false),
                7,
                List.of(new ViewItem(dentist, null), new ViewItem(standup, LocalDate.of(2026, 10, 6))));

        views.save(jobId, answer);
        jpa.flush();

        assertThat(views.findByJobIds(List.of(jobId, UUID.randomUUID()))).containsOnlyKeys(jobId);
        assertThat(views.findByJobIds(List.of(jobId)).get(jobId)).isEqualTo(answer);
    }

    @Test
    void keepsAnAnswerWithoutFiltersOrItems() {
        UUID jobId = job();
        CalendarViewAnswer answer = new CalendarViewAnswer(
                new ViewConditions(LocalDate.of(2026, 9, 28), LocalDate.of(2027, 9, 29), null, null, null, true),
                0,
                List.of());

        views.save(jobId, answer);
        jpa.flush();

        assertThat(views.findByJobIds(List.of(jobId)).get(jobId)).isEqualTo(answer);
    }

    /** 사용자가 한 말은 다른 사용자 글과 같이 잠근다. */
    @Test
    void sealsTheQuery() {
        UUID jobId = job();
        views.save(jobId, answer("산부인과", 1));
        jpa.flush();

        byte[] sealed = jdbc.queryForObject(
                "SELECT query_enc FROM interpretation_job_views WHERE job_id = ?", byte[].class, jobId);
        assertThat(new String(sealed, StandardCharsets.UTF_8)).doesNotContain("산부인과");
    }

    /** 답을 남긴 뒤 잡을 끝내지 못해 다시 돈 시도는 같은 행을 고친다. */
    @Test
    void replacesTheAnswerOfTheSameRequest() {
        UUID jobId = job();
        views.save(jobId, answer("치과", 1));
        jpa.flush();
        views.save(jobId, answer("회의", 3));
        jpa.flush();

        assertThat(views.findByJobIds(List.of(jobId)).get(jobId).total()).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM interpretation_job_views", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void goesAwayWithItsRequest() {
        UUID jobId = job();
        views.save(jobId, answer("치과", 1));
        jpa.flush();

        jdbc.update("DELETE FROM interpretation_jobs WHERE id = ?", jobId);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM interpretation_job_views WHERE job_id = ?", Integer.class, jobId))
                .isZero();
    }

    private static CalendarViewAnswer answer(String query, int total) {
        return new CalendarViewAnswer(
                new ViewConditions(LocalDate.of(2026, 10, 6), LocalDate.of(2026, 10, 7), null, query, null, false),
                total,
                List.of());
    }

    private UUID job() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO interpretation_jobs (id, user_id, input_source, status, created_at)
                VALUES (?, ?, 'text', 'DONE', ?)
                """,
                id,
                userId,
                Timestamp.from(Instant.parse("2026-09-28T03:00:00Z")));
        return id;
    }
}
