package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Arrays;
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

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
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

        assertThat(funnel.countSteps(
                        steps("add_button_expanded"), window(), FunnelMode.INDEPENDENT, EventFilter.none()))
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

        assertThat(funnel.countSteps(
                        steps("add_button_expanded", "import_submitted"),
                        window(),
                        FunnelMode.INDEPENDENT,
                        EventFilter.none()))
                .containsExactly(new FunnelStep("add_button_expanded", 1, 1), new FunnelStep("import_submitted", 0, 0));
    }

    /** 배열 순서가 곧 화면 순서다. 질의가 정렬을 바꿔 돌려주면 퍼널이 뒤집힌다. */
    @Test
    @DisplayName("준 순서 그대로 돌려준다")
    void handsBackTheStepsInTheOrderGiven() {
        UUID user = user();
        event(user, "import_submitted", INSIDE, "{}");
        event(user, "add_button_expanded", INSIDE, "{}");

        assertThat(funnel.countSteps(
                        steps("add_button_expanded", "import_submitted"),
                        window(),
                        FunnelMode.INDEPENDENT,
                        EventFilter.none()))
                .extracting(FunnelStep::name)
                .containsExactly("add_button_expanded", "import_submitted");
    }

    /** 반쯤 열린 구간이라 연속한 두 구간이 같은 행을 두 번 세지 않는다. */
    @Test
    @DisplayName("기간 경계는 시작을 포함하고 끝을 포함하지 않는다")
    void treatsTheWindowAsHalfOpen() {
        event(user(), "add_button_expanded", FROM, "{}");
        event(user(), "add_button_expanded", TO, "{}");

        assertThat(funnel.countSteps(
                        steps("add_button_expanded"), window(), FunnelMode.INDEPENDENT, EventFilter.none()))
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

        assertThat(funnel.breakDownBy("add_action_selected", "action", window(), EventFilter.none()))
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

        assertThat(funnel.breakDownBy("add_action_selected", "action", window(), EventFilter.none()))
                .containsExactly(new FunnelValueCount("camera", 1, 1));
    }

    @Test
    @DisplayName("다른 이름의 이벤트는 섞이지 않는다")
    void doesNotMixOtherEventsIntoTheBreakdown() {
        event(user(), "add_action_selected", INSIDE, "{\"action\":\"camera\"}");
        event(user(), "import_submitted", INSIDE, "{\"action\":\"camera\"}");

        assertThat(funnel.breakDownBy("add_action_selected", "action", window(), EventFilter.none()))
                .containsExactly(new FunnelValueCount("camera", 1, 1));
    }

    /**
     * 직접 만들기로 끝낸 사람은 {@code import_submitted}를 보내지 않는다. 합친 단계의 사람 수는 두 이벤트의
     * 사람 수 합이 아니라 합집합이다 — 한 사람이 둘 다 했을 수 있다.
     */
    @Test
    @DisplayName("여러 이벤트로 된 단계는 어느 쪽이든 한 사람을 한 번 세고 이벤트별 수를 함께 준다")
    void countsACompositeStepAsTheUnionAndKeepsEachPart() {
        UUID both = user();
        event(both, "import_submitted", INSIDE, "{}");
        event(both, "manual_event_created", INSIDE, "{}");
        event(user(), "manual_event_created", INSIDE, "{}");

        List<FunnelStep> counted = funnel.countSteps(
                List.of(new FunnelStepDefinition(
                        "input_completed", List.of("import_submitted", "manual_event_created"))),
                window(),
                FunnelMode.INDEPENDENT,
                EventFilter.none());

        assertThat(counted)
                .containsExactly(new FunnelStep(
                        "input_completed",
                        2,
                        3,
                        List.of(
                                new FunnelValueCount("import_submitted", 1, 1),
                                new FunnelValueCount("manual_event_created", 2, 2))));
    }

    /**
     * 같은 세션 모드는 앞 단계를 <b>같은 세션에서, 먼저</b> 한 사람만 다음 단계로 센다. 다른 세션에서
     * 제출했거나 펼치기 전에 제출한 것은 이 길을 지난 것이 아니다.
     */
    @Test
    @DisplayName("같은 세션 모드는 같은 세션에서 앞 단계 뒤에 온 사람만 센다")
    void sameSessionModeCountsOnlyPeopleWhoCameThroughThePreviousStep() {
        UUID session = UUID.randomUUID();
        UUID through = user();
        event(through, "add_button_expanded", INSIDE, "{}", session, null);
        event(through, "add_action_selected", INSIDE.plusSeconds(5), "{}", session, null);
        UUID otherSession = user();
        event(otherSession, "add_button_expanded", INSIDE, "{}", UUID.randomUUID(), null);
        event(otherSession, "add_action_selected", INSIDE.plusSeconds(5), "{}", UUID.randomUUID(), null);
        UUID outOfOrder = user();
        UUID reversed = UUID.randomUUID();
        event(outOfOrder, "add_action_selected", INSIDE, "{}", reversed, null);
        event(outOfOrder, "add_button_expanded", INSIDE.plusSeconds(5), "{}", reversed, null);

        List<FunnelStep> counted = funnel.countSteps(
                steps("add_button_expanded", "add_action_selected"),
                window(),
                FunnelMode.SAME_SESSION,
                EventFilter.none());

        assertThat(counted)
                .containsExactly(
                        new FunnelStep("add_button_expanded", 3, 3), new FunnelStep("add_action_selected", 1, 1));
    }

    @Test
    @DisplayName("독립 모드는 앞 단계를 묻지 않는다")
    void independentModeDoesNotAskAboutThePreviousStep() {
        event(user(), "add_action_selected", INSIDE, "{}", UUID.randomUUID(), null);

        assertThat(funnel.countSteps(
                        steps("add_button_expanded", "add_action_selected"),
                        window(),
                        FunnelMode.INDEPENDENT,
                        EventFilter.none()))
                .extracting(FunnelStep::users)
                .containsExactly(0L, 1L);
    }

    /** 문자열로 비교하면 1.10이 1.9보다 작다. 1.4와 1.4.0은 같은 버전이다. */
    @Test
    @DisplayName("최소 앱 버전은 자리마다 숫자로 비교하고 정확한 버전은 문자열 그대로 비교한다")
    void filtersByAppVersionNumerically() {
        event(user(), "add_button_expanded", INSIDE, "{}", null, "1.9.2");
        event(user(), "add_button_expanded", INSIDE, "{}", null, "1.10");
        event(user(), "add_button_expanded", INSIDE, "{}", null, "1.4");
        event(user(), "add_button_expanded", INSIDE, "{}", null, null);

        assertThat(countExpanded(EventFilter.of(null, "1.4.0", null, false))).isEqualTo(3);
        assertThat(countExpanded(EventFilter.of(null, "1.10", null, false))).isEqualTo(1);
        assertThat(countExpanded(EventFilter.of("1.9.2", null, null, false))).isEqualTo(1);
    }

    /** 기기 종류를 보내기 전 빌드의 이벤트는 값이 없어 어느 기기로도 세지 않는다. */
    @Test
    @DisplayName("기기 종류로 거르면 그 기기에서 온 이벤트만 단계와 분해에 남는다")
    void filtersByDeviceClass() {
        UUID onPad = user();
        deviceEvent(onPad, "add_action_selected", "{\"action\":\"camera\"}", "pad");
        deviceEvent(user(), "add_action_selected", "{\"action\":\"form\"}", "phone");
        deviceEvent(user(), "add_action_selected", "{\"action\":\"text\"}", null);
        EventFilter padOnly = EventFilter.of(null, null, "pad", false);

        assertThat(funnel.countSteps(steps("add_action_selected"), window(), FunnelMode.INDEPENDENT, padOnly))
                .extracting(FunnelStep::users)
                .containsExactly(1L);
        assertThat(funnel.breakDownBy("add_action_selected", "action", window(), padOnly))
                .containsExactly(new FunnelValueCount("camera", 1, 1));
    }

    @Test
    @DisplayName("시험 계정을 빼면 그 사람의 이벤트는 단계와 분해 어디에도 세지 않는다")
    void excludesTestUsersEverywhere() {
        UUID tester = user();
        jdbc.update("UPDATE users SET is_test = TRUE WHERE id = ?", tester);
        event(tester, "add_action_selected", INSIDE, "{\"action\":\"camera\"}");
        event(user(), "add_action_selected", INSIDE, "{\"action\":\"form\"}");
        EventFilter excludingTesters = EventFilter.of(null, null, null, true);

        assertThat(funnel.countSteps(steps("add_action_selected"), window(), FunnelMode.INDEPENDENT, excludingTesters))
                .extracting(FunnelStep::users)
                .containsExactly(1L);
        assertThat(funnel.breakDownBy("add_action_selected", "action", window(), excludingTesters))
                .containsExactly(new FunnelValueCount("form", 1, 1));
    }

    private long countExpanded(EventFilter filter) {
        return funnel.countSteps(steps("add_button_expanded"), window(), FunnelMode.INDEPENDENT, filter)
                .get(0)
                .users();
    }

    private static List<FunnelStepDefinition> steps(String... names) {
        return Arrays.stream(names).map(FunnelStepDefinition::single).toList();
    }

    private static MetricWindow window() {
        return new MetricWindow(FROM, TO);
    }

    private void event(UUID userId, String name, Instant occurredAt, String props) {
        event(userId, name, occurredAt, props, null, null);
    }

    private void event(UUID userId, String name, Instant occurredAt, String props, UUID sessionId, String appVersion) {
        jdbc.update(
                """
                INSERT INTO analytics_events
                    (id, client_event_id, user_id, name, occurred_at, props, session_id, app_version)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                """,
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId,
                name,
                java.sql.Timestamp.from(occurredAt),
                props,
                sessionId,
                appVersion);
    }

    private void deviceEvent(UUID userId, String name, String props, String deviceClass) {
        jdbc.update(
                """
                INSERT INTO analytics_events
                    (id, client_event_id, user_id, name, occurred_at, props, device_class)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?)
                """,
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId,
                name,
                java.sql.Timestamp.from(INSIDE),
                props,
                deviceClass);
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
