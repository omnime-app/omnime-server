package com.jaeychoi.omnime.infrastructure.persistence.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.util.List;
import java.util.Map;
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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.analytics.AnalyticsEvent;
import com.jaeychoi.omnime.domain.analytics.AnalyticsEventRepository;
import com.jaeychoi.omnime.domain.analytics.AnalyticsProps;
import com.jaeychoi.omnime.domain.analytics.ClientContext;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * <b>중복을 접는 일이 실제로 유니크 제약 위에서 되는지.</b>
 *
 * <p>클라이언트는 유실보다 중복을 택해서, 전송이 실패하면 같은 배치를 다시 보낸다 — 같은
 * {@code client_event_id}가 두 번 도착하는 것이 정상 경로다. 그것이 예외가 아니라 조용한 무시로
 * 끝나는지는 실제 Postgres에서만 확인할 수 있다. {@code ON CONFLICT DO NOTHING}을 빼거나 제약을
 * 잃으면 배치 하나가 통째로 500이 되고, 클라이언트는 그 배치를 영원히 다시 보낸다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class AnalyticsEventBoundaryTest {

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

    private AnalyticsEventRepository events;
    private UUID userId;

    @BeforeEach
    void setUp() {
        events = new JdbcAnalyticsEventRepository(jdbc, new ObjectMapper());
        userId = insertUser();
    }

    @Test
    @DisplayName("같은 배치가 두 번 와도 한 번만 저장된다")
    void foldsARepeatedBatchInsteadOfFailingIt() {
        AnalyticsEvent event = event("add_button_expanded", AnalyticsProps.empty());

        assertThat(events.saveNew(List.of(event))).isEqualTo(1);
        assertThat(events.saveNew(List.of(event)))
                .as("두 번째는 예외가 아니라 조용한 무시로 끝나야 한다")
                .isZero();
        assertThat(countFor(userId)).isEqualTo(1);
    }

    @Test
    @DisplayName("한 배치에 중복이 섞여 있어도 새것만 들어간다")
    void keepsTheNewOnesWhenABatchOverlapsWithWhatIsAlreadyStored() {
        AnalyticsEvent first = event("add_button_expanded", AnalyticsProps.empty());
        events.saveNew(List.of(first));

        int saved = events.saveNew(List.of(first, event("import_submitted", AnalyticsProps.empty())));

        assertThat(saved).isEqualTo(1);
        assertThat(countFor(userId)).isEqualTo(2);
    }

    @Test
    @DisplayName("속성은 jsonb로 그대로 읽힌다")
    void storesPropsAsQueryableJson() {
        events.saveNew(List.of(event("add_action_selected", new AnalyticsProps(Map.of("action", "camera")))));

        String action = jdbc.queryForObject(
                "SELECT props->>'action' FROM analytics_events WHERE user_id = ?", String.class, userId);

        assertThat(action).as("퍼널의 분해는 이 값을 SQL에서 읽는다. 문자열로 넣으면 그때 파싱이 필요해진다").isEqualTo("camera");
    }

    /** 시간대를 잃으면 기간 집계가 통째로 어긋난다. */
    @Test
    @DisplayName("기기 시각과 서버 시각을 둘 다 남긴다")
    void keepsBothTheDeviceClockAndOurOwn() {
        Instant occurredAt = Instant.parse("2026-09-05T06:12:34.567Z");
        events.saveNew(List.of(event("proposal_accepted", AnalyticsProps.empty(), occurredAt)));

        Map<String, Object> row =
                jdbc.queryForMap("SELECT occurred_at, received_at FROM analytics_events WHERE user_id = ?", userId);

        assertThat(((java.sql.Timestamp) row.get("occurred_at")).toInstant()).isEqualTo(occurredAt);
        assertThat(row.get("received_at")).isNotNull();
    }

    @Test
    @DisplayName("빌드 번호와 기기 종류를 칸으로 남기고, 보내지 않은 옛 빌드는 비워 둔다")
    void storesTheBuildAndDeviceClassWhenSent() {
        events.saveNew(List.of(event("tab_viewed", AnalyticsProps.empty())));
        events.saveNew(List.of(AnalyticsEvent.received(
                UUID.randomUUID(),
                userId,
                "tab_viewed",
                Instant.parse("2026-09-05T06:00:00Z"),
                null,
                null,
                AnalyticsProps.empty(),
                new ClientContext("1.0", "26.5.0", "ko_KR", "Asia/Seoul", null, null),
                Instant.parse("2026-09-05T07:00:00Z"))));

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT app_build, device_class FROM analytics_events WHERE user_id = ? ORDER BY app_build NULLS LAST",
                userId);

        assertThat(rows)
                .extracting(row -> row.get("app_build"), row -> row.get("device_class"))
                .containsExactly(tuple("42", "phone"), tuple(null, null));
    }

    private int countFor(UUID user) {
        Integer count =
                jdbc.queryForObject("SELECT count(*) FROM analytics_events WHERE user_id = ?", Integer.class, user);
        return count == null ? 0 : count;
    }

    private AnalyticsEvent event(String name, AnalyticsProps props) {
        return event(name, props, Instant.parse("2026-09-05T06:00:00Z"));
    }

    private AnalyticsEvent event(String name, AnalyticsProps props, Instant occurredAt) {
        return AnalyticsEvent.received(
                UUID.randomUUID(),
                userId,
                name,
                occurredAt,
                "anonymous-1",
                UUID.randomUUID(),
                props,
                new ClientContext("1.0", "26.5.0", "ko_KR", "Asia/Seoul", "42", "phone"),
                Instant.parse("2026-09-05T07:00:00Z"));
    }

    private UUID insertUser() {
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
