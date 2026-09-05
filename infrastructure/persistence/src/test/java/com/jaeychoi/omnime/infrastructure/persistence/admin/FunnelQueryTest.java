package com.jaeychoi.omnime.infrastructure.persistence.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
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

import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 퍼널 질의는 <b>실제 Postgres에서만</b> 확인할 수 있다. jsonb 연산자, {@code DISTINCT} 집계, 배열
 * 바인딩은 어느 것도 인메모리 대역으로 흉내 낼 수 없고, 틀리면 화면에 그럴듯한 숫자가 그대로 뜬다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class FunnelQueryTest {

    private static final Instant FROM = Instant.parse("2026-09-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-09-08T00:00:00Z");
    private static final Instant INSIDE = Instant.parse("2026-09-03T00:00:00Z");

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

    private FunnelRepository funnel;

    @BeforeEach
    void setUp() {
        funnel = new JdbcFunnelRepository(jdbc);
        jdbc.update("DELETE FROM analytics_events");
    }

    /**
     * <b>사람 수와 이벤트 수를 나눠 센다.</b> 한 사람이 세 번 누른 것을 세 사람으로 읽으면 이탈률이
     * 통째로 거짓이 된다.
     */
    @Test
    @DisplayName("같은 사람이 여러 번 눌러도 사람 수는 하나다")
    void countsPeopleAndEventsSeparately() {
        UUID alone = user();
        event(alone, "add_button_expanded", INSIDE, "{}");
        event(alone, "add_button_expanded", INSIDE, "{}");
        event(alone, "add_button_expanded", INSIDE, "{}");
        event(user(), "add_button_expanded", INSIDE, "{}");

        assertThat(funnel.countSteps(List.of("add_button_expanded"), window()))
                .containsExactly(new FunnelStep("add_button_expanded", 2, 4));
    }

    /**
     * 질의 결과에서 빠지면 화면에서 그 단계가 통째로 사라진다. 그러면 "여기서 전부 이탈했다"와
     * "아직 아무도 오지 않았다"가 같아 보인다.
     */
    @Test
    @DisplayName("한 건도 없는 단계도 0으로 자리를 지킨다")
    void keepsEmptyStepsInPlace() {
        event(user(), "add_button_expanded", INSIDE, "{}");

        assertThat(funnel.countSteps(List.of("add_button_expanded", "import_submitted"), window()))
                .containsExactly(new FunnelStep("add_button_expanded", 1, 1), new FunnelStep("import_submitted", 0, 0));
    }

    /** 배열 순서가 곧 화면 순서다. 질의가 정렬을 바꿔 돌려주면 퍼널이 뒤집힌다. */
    @Test
    @DisplayName("준 순서 그대로 돌려준다")
    void handsBackTheStepsInTheOrderGiven() {
        UUID user = user();
        event(user, "import_submitted", INSIDE, "{}");
        event(user, "add_button_expanded", INSIDE, "{}");

        assertThat(funnel.countSteps(List.of("add_button_expanded", "import_submitted"), window()))
                .extracting(FunnelStep::name)
                .containsExactly("add_button_expanded", "import_submitted");
    }

    /** 반쯤 열린 구간이라 연속한 두 구간이 같은 행을 두 번 세지 않는다. */
    @Test
    @DisplayName("기간 경계는 시작을 포함하고 끝을 포함하지 않는다")
    void treatsTheWindowAsHalfOpen() {
        event(user(), "add_button_expanded", FROM, "{}");
        event(user(), "add_button_expanded", TO, "{}");

        assertThat(funnel.countSteps(List.of("add_button_expanded"), window()))
                .containsExactly(new FunnelStep("add_button_expanded", 1, 1));
    }

    @Test
    @DisplayName("속성 값별로 쪼개고 많이 일어난 것부터 준다")
    void breaksDownByPropAndPutsTheBusiestFirst() {
        UUID first = user();
        UUID second = user();
        event(first, "add_action_selected", INSIDE, "{\"action\":\"camera\"}");
        event(second, "add_action_selected", INSIDE, "{\"action\":\"camera\"}");
        event(first, "add_action_selected", INSIDE, "{\"action\":\"form\"}");

        assertThat(funnel.breakDownBy("add_action_selected", "action", window()))
                .containsExactly(new FunnelValueCount("camera", 2, 2), new FunnelValueCount("form", 1, 1));
    }

    /**
     * {@code props}에 그 키가 없다는 것은 "값이 비었다"가 아니라 그 이벤트가 이 축과 무관하다는
     * 뜻이다. 빈 칸을 하나 만들어 두면 분해가 아니라 잡동사니가 된다.
     */
    @Test
    @DisplayName("그 키가 없는 이벤트는 분해에서 빠진다")
    void leavesOutEventsThatDoNotCarryTheKey() {
        event(user(), "add_action_selected", INSIDE, "{\"action\":\"camera\"}");
        event(user(), "add_action_selected", INSIDE, "{}");

        assertThat(funnel.breakDownBy("add_action_selected", "action", window()))
                .containsExactly(new FunnelValueCount("camera", 1, 1));
    }

    @Test
    @DisplayName("다른 이름의 이벤트는 섞이지 않는다")
    void doesNotMixOtherEventsIntoTheBreakdown() {
        event(user(), "add_action_selected", INSIDE, "{\"action\":\"camera\"}");
        event(user(), "import_submitted", INSIDE, "{\"action\":\"camera\"}");

        assertThat(funnel.breakDownBy("add_action_selected", "action", window()))
                .containsExactly(new FunnelValueCount("camera", 1, 1));
    }

    private static MetricWindow window() {
        return new MetricWindow(FROM, TO);
    }

    private void event(UUID userId, String name, Instant occurredAt, String props) {
        jdbc.update(
                """
                INSERT INTO analytics_events (id, client_event_id, user_id, name, occurred_at, props)
                VALUES (?, ?, ?, ?, ?, ?::jsonb)
                """,
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId,
                name,
                java.sql.Timestamp.from(occurredAt),
                props);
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
