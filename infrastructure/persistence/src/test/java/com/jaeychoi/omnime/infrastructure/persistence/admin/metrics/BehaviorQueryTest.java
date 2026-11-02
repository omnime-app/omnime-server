package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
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

import com.jaeychoi.omnime.domain.admin.behavior.AbandonedEntry;
import com.jaeychoi.omnime.domain.admin.behavior.BehaviorStep;
import com.jaeychoi.omnime.domain.admin.feature.FeatureDay;
import com.jaeychoi.omnime.domain.admin.feature.ServerFeature;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.screentime.ScreenTimeSummary;
import com.jaeychoi.omnime.domain.admin.screentime.SessionLengthBucket;
import com.jaeychoi.omnime.domain.admin.screentime.TabDay;
import com.jaeychoi.omnime.domain.admin.screentime.TabTime;
import com.jaeychoi.omnime.domain.admin.screentime.TabTransition;
import com.jaeychoi.omnime.domain.admin.settings.ChangedSetting;
import com.jaeychoi.omnime.domain.admin.settings.InquiryCount;
import com.jaeychoi.omnime.domain.admin.settings.NotificationPreference;
import com.jaeychoi.omnime.domain.admin.settings.OpenedSettingsItem;
import com.jaeychoi.omnime.domain.admin.settings.ValueUsers;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 사용 행동 질의는 jsonb 속성, 창 함수, {@code percentile_cont}, 쉼표 펼치기에 기대므로 실제 Postgres에서만 확인할 수 있다. 틀리면
 * 화면에 그럴듯한 숫자가 그대로 뜬다.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class BehaviorQueryTest {

    private static final Instant FROM = Instant.parse("2026-10-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-10-03T00:00:00Z");
    private static final Instant DAY1 = Instant.parse("2026-10-01T03:00:00Z");
    private static final Instant DAY2 = Instant.parse("2026-10-02T03:00:00Z");
    private static final Duration AI_LIMIT = Duration.ofMinutes(30);

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private AdminRows rows;
    private JdbcBehaviorEventRepository events;
    private JdbcScreenTimeRepository screenTime;
    private JdbcSettingsBehaviorRepository settings;
    private final MetricWindow window = new MetricWindow(FROM, TO);

    @BeforeEach
    void setUp() {
        rows = new AdminRows(jdbc);
        rows.clear();
        events = new JdbcBehaviorEventRepository(jdbc);
        screenTime = new JdbcScreenTimeRepository(jdbc);
        settings = new JdbcSettingsBehaviorRepository(jdbc);
    }

    @Test
    @DisplayName("사용 행동 질의가 전부 필터를 건 채 실제 스키마에서 돈다")
    void behaviorQueriesRunWithEveryFilter() {
        JdbcFeatureTrendRepository trend = new JdbcFeatureTrendRepository(jdbc);
        EventFilter filter = EventFilter.of("1.10.0", null, "phone", true);

        assertThatCode(() -> {
                    events.measuredSince();
                    events.activeUsers(window, filter);
                    events.countCumulative(
                            List.of(BehaviorStep.of("a", "x"), BehaviorStep.where("b", "y", "k", "v")), window, filter);
                    events.abandonedEntries(window, filter);
                    screenTime.summary(window, filter);
                    screenTime.tabs(window, filter, AI_LIMIT);
                    screenTime.sessionLengths(window, filter, List.of(0, 10));
                    screenTime.daily(window, filter, AI_LIMIT);
                    screenTime.transitions(window, filter);
                    settings.settingsVisitors(window, filter);
                    settings.changers(window, filter);
                    settings.opened(window, filter);
                    settings.changed(window, filter);
                    settings.themes(window, filter);
                    settings.automationModes(true);
                    settings.notifications(true);
                    settings.inquiries(window, true);
                    trend.eventByDay("tab_viewed", window, filter);
                    for (ServerFeature feature : ServerFeature.values()) {
                        trend.serverByDay(feature, window, true);
                    }
                })
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("측정 시작은 처음 받은 시각이고, 활성은 시험 계정을 뺀 이벤트 보낸 사람이다")
    void measuredSinceIsTheFirstReceivedEvent() {
        UUID user = rows.user(FROM);
        UUID tester = rows.user(FROM);
        rows.markTest(tester);
        rows.event(user, "app_foregrounded", DAY1, "{}", null, Instant.parse("2026-09-30T10:00:00Z"));
        rows.event(tester, "app_foregrounded", DAY1, "{}", null, Instant.parse("2026-09-29T10:00:00Z"));

        assertThat(events.measuredSince()).contains(Instant.parse("2026-09-29T10:00:00Z"));
        assertThat(events.activeUsers(window, EventFilter.of(null, null, null, true)))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("온보딩 단계는 앞 단계를 모두 거친 사람만 세고, 같은 순간의 순서는 묻지 않는다")
    void cumulativeStepsRequireEveryEarlierStep() {
        UUID finisher = rows.user(FROM);
        UUID stray = rows.user(FROM);
        // 첫 장면이 시작보다 먼저 찍혀도 센다.
        rows.event(finisher, "onboarding_scene_viewed", DAY1, "{\"scene\":\"calendar\"}");
        rows.event(finisher, "onboarding_started", DAY1.plusMillis(5), "{}");
        rows.event(finisher, "onboarding_scene_viewed", DAY1.plusSeconds(3), "{\"scene\":\"assistant\"}");
        rows.event(finisher, "onboarding_scene_viewed", DAY1.plusSeconds(5), "{\"scene\":\"calendar\"}");
        rows.event(stray, "onboarding_scene_viewed", DAY1, "{\"scene\":\"calendar\"}");

        List<FunnelStep> steps = events.countCumulative(
                List.of(
                        BehaviorStep.of("started", "onboarding_started"),
                        BehaviorStep.where("calendar", "onboarding_scene_viewed", "scene", "calendar"),
                        BehaviorStep.where("assistant", "onboarding_scene_viewed", "scene", "assistant"),
                        BehaviorStep.where("types", "onboarding_scene_viewed", "scene", "types")),
                window,
                EventFilter.none());

        assertThat(steps)
                .extracting(FunnelStep::name, FunnelStep::users, FunnelStep::events)
                .containsExactly(
                        tuple("started", 1L, 1L),
                        tuple("calendar", 1L, 2L),
                        tuple("assistant", 1L, 1L),
                        tuple("types", 0L, 0L));
    }

    @Test
    @DisplayName("보내지 않고 닫은 것만 들어온 곳별로 센다")
    void abandonedEntriesCountOnlyUnsentCloses() {
        UUID user = rows.user(FROM);
        rows.event(user, "conversation_closed", DAY1, "{\"entry\":\"tab\",\"sent\":false}");
        rows.event(user, "conversation_closed", DAY1, "{\"entry\":\"tab\",\"sent\":false}");
        rows.event(user, "conversation_closed", DAY1, "{\"entry\":\"widget\",\"sent\":true}");

        assertThat(events.abandonedEntries(window, EventFilter.none()))
                .containsExactly(new AbandonedEntry("tab", 1, 2));
    }

    @Test
    @DisplayName("요약은 한 번 사용을 배경으로 간 것 하나로, 하루는 사람·UTC 날짜로 센다")
    void summaryCountsForegroundSpansPerUserDay() {
        UUID first = rows.user(FROM);
        UUID second = rows.user(FROM);
        rows.event(first, "app_backgrounded", DAY1, "{\"foreground_seconds\":20}");
        rows.event(first, "app_backgrounded", DAY1.plusSeconds(600), "{\"foreground_seconds\":40}");
        rows.event(first, "tab_viewed", DAY1, "{\"tab\":\"upcoming\",\"via\":\"app_start\"}");
        rows.event(first, "tab_viewed", DAY1.plusSeconds(30), "{\"tab\":\"calendar\",\"via\":\"tap\"}");
        rows.event(second, "app_backgrounded", DAY1, "{\"foreground_seconds\":100}");

        ScreenTimeSummary summary = screenTime.summary(window, EventFilter.none());

        assertThat(summary).isEqualTo(new ScreenTimeSummary(2, 80, 40, 1.5, 1.0 / 3));
    }

    @Test
    @DisplayName("탭은 떠날 때 실린 체류로, AI는 같은 세션의 열기 → 다음 닫기(30분 안)로 잰다")
    void tabsMeasureDwellAndPairAiVisits() {
        UUID user = rows.user(FROM);
        UUID session = UUID.randomUUID();
        rows.event(user, "tab_viewed", DAY1, "{\"tab\":\"upcoming\",\"via\":\"app_start\"}", session, null);
        rows.event(
                user,
                "tab_viewed",
                DAY1.plusSeconds(30),
                "{\"tab\":\"calendar\",\"via\":\"tap\",\"prev_tab\":\"upcoming\",\"prev_seconds\":30}",
                session,
                null);
        rows.event(
                user,
                "tab_viewed",
                DAY2,
                "{\"tab\":\"upcoming\",\"via\":\"tap\",\"prev_tab\":\"calendar\",\"prev_seconds\":10}",
                session,
                null);
        rows.event(user, "conversation_opened", DAY1.plusSeconds(100), "{\"entry\":\"tab\"}", session, null);
        rows.event(
                user, "conversation_closed", DAY1.plusSeconds(160), "{\"entry\":\"tab\",\"sent\":true}", session, null);
        // 닫기를 40분 뒤에야 받은 방문은 버린다.
        rows.event(user, "conversation_opened", DAY1.plusSeconds(1000), "{\"entry\":\"tab\"}", session, null);
        rows.event(
                user,
                "conversation_closed",
                DAY1.plusSeconds(3400),
                "{\"entry\":\"tab\",\"sent\":false}",
                session,
                null);
        // 기간 끝 직전에 열고 끝 뒤에 닫은 방문은 센다.
        rows.event(user, "conversation_opened", TO.minusSeconds(20), "{\"entry\":\"widget\"}", session, null);
        rows.event(
                user,
                "conversation_closed",
                TO.plusSeconds(20),
                "{\"entry\":\"widget\",\"sent\":false}",
                session,
                null);
        // 세션이 없는 열기는 잇지 않는다.
        rows.event(user, "conversation_opened", DAY2.plusSeconds(10), "{\"entry\":\"tab\"}", null, null);
        rows.event(user, "conversation_closed", DAY2.plusSeconds(15), "{\"entry\":\"tab\",\"sent\":false}", null, null);

        List<TabTime> tabs = screenTime.tabs(window, EventFilter.none(), AI_LIMIT);

        assertThat(tabs)
                .extracting(TabTime::tab, TabTime::visits, TabTime::users, TabTime::totalSeconds)
                .containsExactlyInAnyOrder(
                        tuple("upcoming", 2L, 1L, 30L), tuple("calendar", 1L, 1L, 10L), tuple("ai", 4L, 1L, 100L));
        assertThat(tabs)
                .filteredOn(tab -> tab.tab().equals("ai"))
                .extracting(TabTime::medianSeconds)
                .containsExactly(50.0);
        assertThat(screenTime.daily(window, EventFilter.none(), AI_LIMIT))
                .containsExactly(
                        new TabDay(LocalDate.parse("2026-10-01"), "ai", 60),
                        new TabDay(LocalDate.parse("2026-10-01"), "upcoming", 30),
                        new TabDay(LocalDate.parse("2026-10-02"), "ai", 40),
                        new TabDay(LocalDate.parse("2026-10-02"), "calendar", 10));
        assertThat(screenTime.transitions(window, EventFilter.none()))
                .containsExactly(
                        new TabTransition("calendar", "upcoming", 1, 0),
                        new TabTransition("upcoming", "calendar", 1, 0));
    }

    @Test
    @DisplayName("한 번 사용 길이는 경계 이상 다음 경계 미만의 칸에 든다")
    void sessionLengthsFallIntoLowerBoundBuckets() {
        UUID user = rows.user(FROM);
        rows.event(user, "app_backgrounded", DAY1, "{\"foreground_seconds\":5}");
        rows.event(user, "app_backgrounded", DAY1, "{\"foreground_seconds\":10}");
        rows.event(user, "app_backgrounded", DAY1, "{\"foreground_seconds\":700}");
        rows.event(user, "app_backgrounded", DAY1, "{\"foreground_seconds\":\"broken\"}");

        assertThat(screenTime.sessionLengths(window, EventFilter.none(), List.of(0, 10, 30, 600)))
                .containsExactly(
                        new SessionLengthBucket(0, 1), new SessionLengthBucket(10, 1), new SessionLengthBucket(600, 1));
    }

    @Test
    @DisplayName("외관 변경은 항목마다 펴고, 시간대와 바깥 캘린더 연결·끊기를 함께 센다")
    void changedSettingsSplitAppearanceKeys() {
        UUID first = rows.user(FROM);
        UUID second = rows.user(FROM);
        rows.event(first, "appearance_changed", DAY1, "{\"changed\":\"theme,week_start\",\"theme\":\"ocean\"}");
        rows.event(second, "appearance_changed", DAY1, "{\"changed\":\"theme\",\"theme\":\"forest\"}");
        rows.event(second, "timezone_changed", DAY1, "{\"mode\":\"fixed\"}");
        rows.event(first, "calendar_import_connected", DAY1, "{\"provider\":\"naver\",\"result\":\"ok\"}");
        rows.event(first, "calendar_import_connected", DAY1, "{\"provider\":\"naver\",\"result\":\"failed\"}");
        rows.event(first, "calendar_import_disconnected", DAY1, "{\"provider\":\"naver\"}");
        rows.event(first, "calendar_import_synced", DAY1, "{\"provider\":\"naver\",\"result\":\"ok\"}");
        rows.event(first, "screen_viewed", DAY1, "{\"screen\":\"settings_appearance\"}");
        rows.event(first, "screen_viewed", DAY1, "{\"screen\":\"settings_appearance\"}");
        rows.event(second, "tab_viewed", DAY1, "{\"tab\":\"settings\",\"via\":\"tap\"}");

        assertThat(settings.changed(window, EventFilter.none()))
                .containsExactly(
                        new ChangedSetting("calendar_sync", 1, 2),
                        new ChangedSetting("theme", 2, 2),
                        new ChangedSetting("timezone", 1, 1),
                        new ChangedSetting("week_start", 1, 1));
        assertThat(settings.changers(window, EventFilter.none())).isEqualTo(2);
        assertThat(settings.opened(window, EventFilter.none()))
                .containsExactly(new OpenedSettingsItem("appearance", 1, 2));
        assertThat(settings.settingsVisitors(window, EventFilter.none())).isEqualTo(2);
    }

    @Test
    @DisplayName("지금 테마는 사람마다 마지막으로 앞에 나왔을 때의 값이고, 자동화·알림·문의는 서버 표에서 센다")
    void currentSettingsComeFromLastForegroundAndServerTables() {
        UUID first = rows.user(FROM);
        UUID second = rows.user(FROM);
        UUID tester = rows.user(FROM);
        rows.markTest(tester);
        rows.event(first, "app_foregrounded", DAY1, "{\"theme\":\"ocean\"}");
        rows.event(first, "app_foregrounded", DAY2, "{\"theme\":\"forest\"}");
        rows.event(second, "app_foregrounded", DAY1, "{\"theme\":\"forest\"}");
        rows.automation(first, "AUTOMATIC", FROM);
        rows.automation(second, "MANUAL", FROM);
        rows.automation(tester, "MANUAL", FROM);
        rows.notifications(first, true, false);
        rows.notifications(second, false, false);
        rows.notifications(tester, false, false);
        rows.inquiry(first, "BUG", DAY1);
        rows.inquiry(second, "BUG", DAY2);
        rows.inquiry(second, "FEATURE", DAY2);
        rows.inquiry(second, "BUG", TO.plusSeconds(1));
        rows.inquiry(tester, "BUG", DAY1);

        assertThat(settings.themes(window, EventFilter.none())).containsExactly(new ValueUsers("forest", 2));
        assertThat(settings.automationModes(true))
                .containsExactly(new ValueUsers("AUTOMATIC", 1), new ValueUsers("MANUAL", 1));
        assertThat(settings.notifications(true))
                .startsWith(
                        new NotificationPreference("push", 1, 2),
                        new NotificationPreference("requested_analysis", 2, 2))
                .contains(new NotificationPreference("marketing_push", 0, 2))
                .hasSize(6);
        assertThat(settings.inquiries(window, true))
                .containsExactly(new InquiryCount("BUG", 2), new InquiryCount("FEATURE", 1));
    }

    @Test
    @DisplayName("기능 항목의 하루별 수는 UTC 날짜로 묶는다")
    void featureTrendGroupsByUtcDay() {
        UUID user = rows.user(FROM);
        rows.event(user, "conversation_opened", DAY1, "{}");
        rows.event(user, "conversation_opened", DAY1.plusSeconds(60), "{}");
        rows.event(user, "conversation_opened", DAY2, "{}");

        assertThat(new JdbcFeatureTrendRepository(jdbc).eventByDay("conversation_opened", window, EventFilter.none()))
                .containsExactly(
                        new FeatureDay(LocalDate.parse("2026-10-01"), 1, 2),
                        new FeatureDay(LocalDate.parse("2026-10-02"), 1, 1));
    }
}
