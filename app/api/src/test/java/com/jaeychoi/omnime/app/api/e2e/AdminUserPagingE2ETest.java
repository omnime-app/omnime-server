package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
 * 회원 목록을 페이지 번호로 넘기는 것을 실제 Postgres로 본다. 쪽을 넘겨도 사람이 겹치거나 빠지지 않고,
 * 총 인원은 검색 조건을 따라야 한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminUserPagingE2ETest {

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
    @DisplayName("쪽을 넘기면 최근 가입순으로 이어지고, 총 인원은 검색 조건을 따른다")
    void pagesContinueInSignupOrder() throws Exception {
        String prefix = "page-" + UUID.randomUUID().toString().substring(0, 8);
        Instant base = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        List<String> newestFirst = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            String nickname = prefix + "-" + i;
            newUser(nickname, base.plus(i, ChronoUnit.MINUTES));
            newestFirst.addFirst(nickname);
        }

        JsonNode first = page(prefix, 0, 2);
        JsonNode second = page(prefix, 1, 2);

        assertThat(nicknames(first)).containsExactly(newestFirst.get(0), newestFirst.get(1));
        assertThat(nicknames(second)).containsExactly(newestFirst.get(2));
        assertThat(first.get("totalElements").asLong()).isEqualTo(3);
        assertThat(first.get("page").asInt()).isZero();
        assertThat(first.get("size").asInt()).isEqualTo(2);
    }

    @Test
    @DisplayName("기본은 탈퇴한 회원까지 전부이고, 상태로 거르면 이용 중·탈퇴만 남는다 — 익명화된 회원은 id만")
    void filtersByWithdrawal() throws Exception {
        String prefix = "status-" + UUID.randomUUID().toString().substring(0, 8);
        Instant base = Instant.now().minus(40, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        UUID active = newUser(prefix + "-active", base);
        UUID withdrawn = newUser(prefix + "-withdrawn", base.plus(1, ChronoUnit.MINUTES));
        UUID anonymized = newUser(prefix + "-anonymized", base.plus(2, ChronoUnit.MINUTES));
        Instant withdrawnAt = base.plus(1, ChronoUnit.DAYS);
        jdbc.update(
                "UPDATE users SET deleted_at = ? WHERE id IN (?, ?)",
                Timestamp.from(withdrawnAt),
                withdrawn,
                anonymized);
        jdbc.update(
                "UPDATE users SET anonymized_at = ? WHERE id = ?",
                Timestamp.from(withdrawnAt.plus(30, ChronoUnit.DAYS)),
                anonymized);

        JsonNode all = json.readTree(get("/admin/v1/users?q=" + prefix).getBody());
        JsonNode onlyActive = json.readTree(
                get("/admin/v1/users?q=" + prefix + "&status=ACTIVE").getBody());
        JsonNode onlyWithdrawn = json.readTree(
                get("/admin/v1/users?q=" + prefix + "&status=WITHDRAWN").getBody());

        assertThat(all.get("totalElements").asLong()).isEqualTo(3);
        assertThat(ids(onlyActive)).containsExactly(active.toString());
        assertThat(ids(onlyWithdrawn)).containsExactly(anonymized.toString(), withdrawn.toString());
        JsonNode first = onlyActive.get("content").get(0);
        assertThat(first.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(first.get("withdrawnAt").isNull()).isTrue();
        assertThat(first.get("anonymized").asBoolean()).isFalse();
        JsonNode gone = onlyWithdrawn.get("content").get(0);
        assertThat(gone.get("status").asText()).isEqualTo("WITHDRAWN");
        assertThat(Instant.parse(gone.get("withdrawnAt").asText())).isEqualTo(withdrawnAt);
        assertThat(gone.get("anonymized").asBoolean()).isTrue();
        assertThat(gone.get("nickname").asText()).isEqualTo(prefix + "-anonymized");
        JsonNode inGrace = onlyWithdrawn.get("content").get(1);
        assertThat(inGrace.get("anonymized").asBoolean()).isFalse();
        assertThat(inGrace.get("nickname").asText()).isEqualTo(prefix + "-withdrawn");
    }

    @Test
    @DisplayName("상태가 셋 밖이면 400이다")
    void unknownStatusIsRejected() {
        assertThat(get("/admin/v1/users?status=GONE").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("음수 쪽은 400이다")
    void negativePageIsRejected() {
        assertThat(get("/admin/v1/users?page=-1").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private JsonNode page(String query, int page, int size) throws Exception {
        ResponseEntity<String> response = get("/admin/v1/users?q=" + query + "&page=" + page + "&size=" + size);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    private ResponseEntity<String> get(String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(viewer);
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private static List<String> nicknames(JsonNode page) {
        List<String> names = new ArrayList<>();
        page.get("content").forEach(member -> names.add(member.get("nickname").asText()));
        return names;
    }

    private static List<String> ids(JsonNode page) {
        List<String> ids = new ArrayList<>();
        page.get("content").forEach(member -> ids.add(member.get("id").asText()));
        return ids;
    }

    private UUID newUser(String nickname, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname, created_at) VALUES (?, 'Asia/Seoul', ?, ?)",
                id,
                nickname,
                Timestamp.from(createdAt));
        return id;
    }
}
