package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.catalog.UnclassifiedEvent;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 분류 안 된 이벤트는 카탈로그 이름 밖·기간 안의 이름별 건수다. {@code NOT IN} 배열 바인딩은 실제 Postgres에서만 확인된다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class UnclassifiedEventQueryTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-10-01T00:00:00Z"), Instant.parse("2026-10-08T00:00:00Z"));
    private static final Instant INSIDE = Instant.parse("2026-10-03T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM analytics_events");
    }

    @Test
    @DisplayName("카탈로그 밖 이벤트만 이름별로 세고, 많은 순이며, 기간 밖은 세지 않는다")
    void countsOnlyNamesOutsideTheCatalog() {
        UUID person = user();
        event(person, "ai_opened", INSIDE);
        event(person, "memo_sent", INSIDE);
        event(person, "add_button_expanded", INSIDE);
        event(person, "add_button_expanded", INSIDE);
        event(person, "memo_sent", Instant.parse("2026-09-30T23:59:59Z"));

        var counted =
                new JdbcUnclassifiedEventRepository(jdbc).countOutside(Set.of("ai_opened"), WINDOW, EventFilter.none());

        assertThat(counted)
                .containsExactly(
                        new UnclassifiedEvent("add_button_expanded", 2), new UnclassifiedEvent("memo_sent", 1));
    }

    @Test
    @DisplayName("시험 계정을 빼면 그 사람의 이벤트는 세지 않는다")
    void excludesTestUsers() {
        UUID tester = user();
        jdbc.update("UPDATE users SET is_test = TRUE WHERE id = ?", tester);
        event(tester, "memo_sent", INSIDE);

        var counted = new JdbcUnclassifiedEventRepository(jdbc)
                .countOutside(Set.of("ai_opened"), WINDOW, EventFilter.of(null, null, null, true));

        assertThat(counted).isEmpty();
    }

    private void event(UUID userId, String name, Instant occurredAt) {
        jdbc.update(
                "INSERT INTO analytics_events (id, client_event_id, user_id, name, occurred_at, props)"
                        + " VALUES (?, ?, ?, ?, ?, '{}'::jsonb)",
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId,
                name,
                Timestamp.from(occurredAt));
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }
}
