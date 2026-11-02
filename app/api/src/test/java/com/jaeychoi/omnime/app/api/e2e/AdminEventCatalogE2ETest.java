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
 * 이벤트 카탈로그·탐색 API의 응답 모양과 막는 규칙을 실제 서버로 본다. 같은 데이터베이스를 다른 E2E와 나눠 쓰므로 값은 아무도 쓰지 않는
 * 2019년 기간에서만 본다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminEventCatalogE2ETest {

    private static final String WINDOW = "from=2019-01-01T00:00:00Z&to=2019-01-03T00:00:00Z";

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
    @DisplayName("VIEWER는 카탈로그를 묶음·이벤트·속성의 칸 이름 그대로 받는다")
    void viewerReadsCatalog() throws Exception {
        JsonNode catalog = body(get("/admin/v1/events/catalog", token(AdminStatus.ACTIVE)));

        assertThat(fields(catalog)).containsExactlyInAnyOrder("groups", "events");
        assertThat(fields(catalog.get("groups").get(0))).containsExactlyInAnyOrder("key", "name");
        assertThat(fields(catalog.get("events").get(0)))
                .containsExactlyInAnyOrder("name", "koreanName", "meaning", "group", "since", "properties");
        JsonNode accepted = find(catalog.get("events"), "proposal_accepted");
        assertThat(fields(accepted.get("properties").get(0))).containsExactlyInAnyOrder("name", "type", "koreanName");
    }

    @Test
    @DisplayName("탐색은 사람·건수·하루별과 카탈로그 속성으로 나눈 것을 준다")
    void exploresCatalogEvent() throws Exception {
        UUID person = user();
        event(person, "conversation_opened", "{\"entry\":\"tab\"}");
        event(person, "conversation_opened", "{\"entry\":\"widget\"}");

        JsonNode explored = body(get(
                "/admin/v1/events/explore?name=conversation_opened&breakdown=entry&excludeTestUsers=false&" + WINDOW,
                token(AdminStatus.ACTIVE)));

        assertThat(fields(explored)).containsExactlyInAnyOrder("name", "users", "count", "daily", "breakdown");
        assertThat(explored.get("users").asLong()).isEqualTo(1);
        assertThat(explored.get("count").asLong()).isEqualTo(2);
        assertThat(explored.get("daily")).hasSize(2);
        assertThat(explored.get("breakdown").get("prop").asText()).isEqualTo("entry");
        assertThat(explored.get("breakdown").get("values")).hasSize(2);
    }

    @Test
    @DisplayName("카탈로그 밖 속성·int 속성은 400, 카탈로그 밖 이벤트는 404, 92일 넘는 기간은 400")
    void refusesWhatTheCatalogDoesNotList() {
        String viewer = token(AdminStatus.ACTIVE);

        assertThat(get("/admin/v1/events/explore?name=conversation_opened&breakdown=email&" + WINDOW, viewer)
                        .getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get("/admin/v1/events/explore?name=import_submitted&breakdown=text_length&" + WINDOW, viewer)
                        .getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get("/admin/v1/events/explore?name=memo_sent&" + WINDOW, viewer)
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get(
                                "/admin/v1/events/explore?name=conversation_opened&from=2019-01-01T00:00:00Z&to=2019-06-01T00:00:00Z",
                                viewer)
                        .getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("카탈로그에 없는데 들어온 이벤트는 이름과 수만 보인다")
    void listsUnclassifiedEvents() throws Exception {
        UUID person = user();
        event(person, "conversation_opened", "{}");
        event(person, "e2e_unlisted_event", "{\"secret\":\"x\"}");

        JsonNode unclassified =
                body(get("/admin/v1/events/unclassified?excludeTestUsers=false&" + WINDOW, token(AdminStatus.ACTIVE)));

        assertThat(unclassified.get("events")).hasSize(1);
        assertThat(fields(unclassified.get("events").get(0))).containsExactlyInAnyOrder("name", "count");
        assertThat(unclassified.get("events").get(0).get("name").asText()).isEqualTo("e2e_unlisted_event");
    }

    @Test
    @DisplayName("정지된 관리자는 카탈로그도 받지 못한다")
    void suspendedAdminIsRefused() {
        assertThat(get("/admin/v1/events/catalog", token(AdminStatus.SUSPENDED)).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    private static JsonNode find(JsonNode events, String name) {
        for (JsonNode event : events) {
            if (event.get("name").asText().equals(name)) {
                return event;
            }
        }
        throw new AssertionError("no event " + name);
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

    private static List<String> fields(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private String token(AdminStatus status) {
        String email = "catalog-" + UUID.randomUUID() + "@omnime.test";
        UUID adminId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, ?)",
                adminId,
                email,
                AdminRole.VIEWER.name(),
                status.name());
        return adminTokens
                .issue(new Admin(adminId, email, "x", AdminRole.VIEWER, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "catalog-" + id.toString().substring(0, 8));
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
                Timestamp.from(Instant.parse("2019-01-02T00:00:00Z")),
                props);
    }
}
