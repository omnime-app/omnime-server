package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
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

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.onboarding.OnboardingFollowUpRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class OnboardingFollowUpQueryTest {

    private static final Instant FROM = Instant.parse("2026-09-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-09-08T00:00:00Z");
    private static final Instant COMPLETED_AT = Instant.parse("2026-09-06T00:00:00Z");
    private static final Duration WEEK = Duration.ofDays(7);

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

    private OnboardingFollowUpRepository followUps;

    @BeforeEach
    void setUp() {
        followUps = new JdbcOnboardingFollowUpRepository(jdbc);
        jdbc.update("DELETE FROM analytics_events");
    }

    @Test
    @DisplayName("온보딩을 끝낸 뒤 7일 안에 가져온 사람만 센다")
    void countsOnlyImportsWithinTheFollowUpWindow() {
        UUID inTime = user();
        event(inTime, "onboarding_completed", COMPLETED_AT);
        event(inTime, "import_submitted", COMPLETED_AT.plus(Duration.ofDays(1)));
        event(inTime, "import_submitted", COMPLETED_AT.plus(Duration.ofDays(3)));
        UUID late = user();
        event(late, "onboarding_completed", COMPLETED_AT);
        event(late, "import_submitted", COMPLETED_AT.plus(Duration.ofDays(8)));

        assertThat(count(EventFilter.none())).isEqualTo(new FunnelStep("first_import", 1, 2));
    }

    @Test
    @DisplayName("온보딩 안에서 끝내기 전에 보낸 가져오기는 세지 않는다")
    void ignoresImportsBeforeCompletion() {
        UUID early = user();
        event(early, "import_submitted", COMPLETED_AT.minus(Duration.ofMinutes(1)));
        event(early, "onboarding_completed", COMPLETED_AT);

        assertThat(count(EventFilter.none())).isEqualTo(new FunnelStep("first_import", 0, 0));
    }

    @Test
    @DisplayName("기간 밖에서 끝낸 사람은 세지 않지만 기간 끝을 넘은 가져오기는 센다")
    void windowSelectsWhoCompletedNotWhenTheyImported() {
        UUID before = user();
        event(before, "onboarding_completed", FROM.minus(Duration.ofDays(1)));
        event(before, "import_submitted", FROM.plus(Duration.ofHours(1)));
        UUID nearEnd = user();
        event(nearEnd, "onboarding_completed", TO.minus(Duration.ofHours(1)));
        event(nearEnd, "import_submitted", TO.plus(Duration.ofDays(2)));

        assertThat(count(EventFilter.none())).isEqualTo(new FunnelStep("first_import", 1, 1));
    }

    @Test
    @DisplayName("시험 계정을 빼면 그 사람의 가져오기도 빠진다")
    void excludesTestUsers() {
        UUID tester = user();
        jdbc.update("UPDATE users SET is_test = true WHERE id = ?", tester);
        event(tester, "onboarding_completed", COMPLETED_AT);
        event(tester, "import_submitted", COMPLETED_AT.plus(Duration.ofHours(2)));

        assertThat(count(EventFilter.of(null, null, null, true))).isEqualTo(new FunnelStep("first_import", 0, 0));
    }

    private FunnelStep count(EventFilter filter) {
        return followUps.countFollowedWithin(
                "first_import", "onboarding_completed", "import_submitted", WEEK, new MetricWindow(FROM, TO), filter);
    }

    private void event(UUID userId, String name, Instant occurredAt) {
        jdbc.update(
                """
                INSERT INTO analytics_events (id, client_event_id, user_id, name, occurred_at, props)
                VALUES (?, ?, ?, ?, ?, '{}'::jsonb)
                """,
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
                .setParameter("nickname", "온보딩-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }
}
