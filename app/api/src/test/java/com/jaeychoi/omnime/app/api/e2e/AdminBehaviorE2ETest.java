package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;

/**
 * 사용 행동 API의 <b>응답 모양</b>과 등급 확인을 실제 서버로 본다. 어드민 화면이 이 칸 이름에 맞춰 만들어지므로 이름이 바뀌면 여기서
 * 깨져야 한다. 같은 데이터베이스를 다른 E2E와 나눠 쓰므로 값은 아무도 쓰지 않는 2020년 기간에서만 본다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminBehaviorE2ETest {

    private static final String WINDOW = "from=2020-01-01T00:00:00Z&to=2020-01-03T00:00:00Z";

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AdminTokenIssuer adminTokens;

    private final ObjectMapper json = new ObjectMapper();

    private final List<UUID> users = new ArrayList<>();

    @BeforeEach
    void cleanUp() {
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
        users.clear();
    }

    @Test
    @DisplayName("VIEWER는 사용 행동 API 여섯 개를 계약의 칸 이름 그대로 받는다")
    void viewerReadsEveryBehaviorEndpointWithContractFields() throws Exception {
        String viewer = token(AdminRole.VIEWER, AdminStatus.ACTIVE);

        assertThat(fields(get("/admin/v1/behavior/screen-time?" + WINDOW, viewer)))
                .contains(
                        "window",
                        "filter",
                        "measuredSince",
                        "summary",
                        "tabs",
                        "sessionLengthHistogram",
                        "daily",
                        "transitions");
        JsonNode screenTime = body(get("/admin/v1/behavior/screen-time?" + WINDOW, viewer));
        assertThat(fields(screenTime.get("summary")))
                .containsExactlyInAnyOrder(
                        "activeUsers",
                        "avgDailyForegroundSeconds",
                        "medianSessionSeconds",
                        "avgSessionsPerUserDay",
                        "avgTabMovesPerSession");
        assertThat(fields(screenTime.get("tabs").get(0)))
                .containsExactlyInAnyOrder("tab", "visits", "users", "medianSeconds", "totalSeconds", "share");
        assertThat(fields(screenTime.get("sessionLengthHistogram").get(0)))
                .containsExactlyInAnyOrder("lowerBoundSeconds", "sessions");
        assertThat(fields(screenTime.get("daily").get(0))).containsExactlyInAnyOrder("day", "tab", "seconds");

        JsonNode features = body(get("/admin/v1/behavior/features?" + WINDOW, viewer));
        assertThat(fields(features)).contains("window", "filter", "measuredSince", "activeUsers", "items");
        assertThat(fields(features.get("items").get(0)))
                .containsExactlyInAnyOrder("key", "group", "source", "users", "count", "userShare");

        JsonNode feature = body(get("/admin/v1/behavior/features/conversation_opened?" + WINDOW, viewer));
        assertThat(fields(feature)).containsExactlyInAnyOrder("key", "users", "count", "daily", "breakdowns");
        assertThat(fields(feature.get("daily").get(0))).containsExactlyInAnyOrder("day", "users", "count");
        assertThat(fields(feature.get("breakdowns").get(0))).containsExactlyInAnyOrder("prop", "values");

        JsonNode settings = body(get("/admin/v1/behavior/settings?" + WINDOW, viewer));
        assertThat(fields(settings))
                .contains(
                        "window",
                        "filter",
                        "measuredSince",
                        "activeUsers",
                        "settingsVisitors",
                        "changers",
                        "opened",
                        "changed",
                        "current",
                        "inquiries");
        assertThat(fields(settings.get("current")))
                .containsExactlyInAnyOrder("themes", "automationModes", "notifications");
        assertThat(fields(settings.get("current").get("notifications").get(0)))
                .containsExactlyInAnyOrder("key", "enabledUsers", "users");

        assertThat(fields(body(get("/admin/v1/behavior/funnels/ai-send?" + WINDOW, viewer))))
                .contains("window", "filter", "steps", "abandonedEntries");
    }

    @Test
    @DisplayName("온보딩 퍼널은 시작 → 장면들 → 완료를 기존 FunnelStep 모양으로 준다")
    void onboardingFunnelUsesTheExistingStepShape() throws Exception {
        UUID user = user();
        event(user, "onboarding_started", "{}");
        event(user, "onboarding_scene_viewed", "{\"scene\":\"calendar\"}");
        event(user, "onboarding_scene_viewed", "{\"scene\":\"assistant\"}");

        JsonNode funnel = body(
                get("/admin/v1/behavior/funnels/onboarding?" + WINDOW, token(AdminRole.VIEWER, AdminStatus.ACTIVE)));

        assertThat(fields(funnel)).contains("window", "filter", "steps");
        JsonNode steps = funnel.get("steps");
        assertThat(fields(steps.get(0))).containsExactlyInAnyOrder("name", "users", "events", "parts", "rate");
        assertThat(steps.findValuesAsText("name"))
                .containsExactly("started", "calendar", "assistant", "types", "completed");
        assertThat(steps.get(2).get("users").asLong()).isEqualTo(1);
        assertThat(steps.get(3).get("users").asLong()).isZero();
    }

    @Test
    @DisplayName("정지된 관리자는 403, 목록에 없는 기능은 404다")
    void suspendedAdminIsForbiddenAndUnknownFeatureIsNotFound() {
        assertThat(get("/admin/v1/behavior/screen-time", token(AdminRole.OWNER, AdminStatus.SUSPENDED))
                        .getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get("/admin/v1/behavior/features/no_such_feature", token(AdminRole.VIEWER, AdminStatus.ACTIVE))
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private ResponseEntity<String> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private JsonNode body(ResponseEntity<String> response) throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    private List<String> fields(ResponseEntity<String> response) throws Exception {
        return fields(body(response));
    }

    private static List<String> fields(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private String token(AdminRole role, AdminStatus status) {
        String email = "behavior-" + UUID.randomUUID() + "@omnime.test";
        UUID adminId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, ?)",
                adminId,
                email,
                role.name(),
                status.name());
        return adminTokens
                .issue(new Admin(adminId, email, "x", role, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "behavior-" + id.toString().substring(0, 8));
        users.add(id);
        return id;
    }

    private void event(UUID userId, String name, String props) {
        jdbc.update(
                "INSERT INTO analytics_events (id, client_event_id, user_id, name, occurred_at, props)"
                        + " VALUES (?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId,
                name,
                Timestamp.from(Instant.parse("2020-01-02T00:00:00Z")),
                props);
    }
}
