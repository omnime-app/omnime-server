package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
 * 회원 목록의 "최근 활동"이 <b>앱이 보낸 이벤트를 서버가 받은 시각</b>인지 실제 Postgres로 본다. 기기 시각이
 * 틀린 이벤트가 섞여도 받은 시각을 따라야 하고, 이벤트가 없는 사람은 비어 있어야 한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminUserLastActiveE2ETest {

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

    private String viewer;

    @BeforeEach
    void setUp() {
        String email = "viewer-" + UUID.randomUUID() + "@omnime.test";
        UUID adminId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', 'VIEWER', 'ACTIVE')",
                adminId,
                email);
        viewer = adminTokens
                .issue(new Admin(adminId, email, "x", AdminRole.VIEWER, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }

    @Test
    @DisplayName("최근 활동은 이벤트를 서버가 마지막으로 받은 시각이다 — 기기 시각이 아니다")
    void lastActiveIsTheLastReceivedEvent() throws Exception {
        String nickname = "seen-" + UUID.randomUUID().toString().substring(0, 8);
        UUID userId = newUser(nickname);
        Instant received = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        event(userId, Instant.now().minus(2, ChronoUnit.DAYS), received.minus(1, ChronoUnit.DAYS));
        // 시계가 한 해 앞선 기기. 받은 시각은 3시간 전이다.
        event(userId, Instant.now().plus(365, ChronoUnit.DAYS), received);

        JsonNode member = onlyMember(nickname);

        assertThat(Instant.parse(member.get("lastActiveAt").asText())).isEqualTo(received);
    }

    @Test
    @DisplayName("이벤트를 보낸 적이 없으면 최근 활동은 비어 있다")
    void noEventsMeansNoLastActive() throws Exception {
        String nickname = "quiet-" + UUID.randomUUID().toString().substring(0, 8);
        newUser(nickname);

        assertThat(onlyMember(nickname).hasNonNull("lastActiveAt")).isFalse();
    }

    private JsonNode onlyMember(String nickname) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(viewer);
        String body = http.exchange(
                        "/admin/v1/users?q=" + nickname, HttpMethod.GET, new HttpEntity<>(headers), String.class)
                .getBody();
        JsonNode content = json.readTree(body).get("content");
        assertThat(content).hasSize(1);
        return content.get(0);
    }

    private UUID newUser(String nickname) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)", id, nickname);
        return id;
    }

    private void event(UUID userId, Instant occurredAt, Instant receivedAt) {
        jdbc.update(
                "INSERT INTO analytics_events (id, client_event_id, user_id, name, occurred_at, received_at)"
                        + " VALUES (?, ?, ?, 'app_opened', ?, ?)",
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId,
                Timestamp.from(occurredAt),
                Timestamp.from(receivedAt));
    }
}
