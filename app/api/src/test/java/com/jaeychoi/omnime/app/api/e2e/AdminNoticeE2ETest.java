package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
import org.springframework.http.MediaType;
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
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * 콘솔의 공지 작성을 <b>실제 HTTP · 실제 Postgres</b>로 두드린다. 쓰고, 고치고, 지우는 한 줄을
 * 그대로 이어 보므로 계약이 어긋나면 응답 JSON에서 바로 드러난다.
 *
 * <p>여기서 못 박는 것은 셋이다 — <b>예약한 공지가 콘솔에는 보이고 사용자에게는 보이지 않는 것</b>,
 * <b>보내지 않은 칸이 그대로 남는 것</b>, 그리고 <b>등급이 쓰기에서 갈리는 것</b>. 앞의 둘은
 * 콘솔과 앱이 같은 표를 다르게 보는 지점이고, 마지막 하나는 콘솔이 화면에서 가려 둔 선을 서버도
 * 지키는지다 — 서버가 느슨하면 그 가림은 아무것도 막지 못한다.
 *
 * <p>관리자를 직접 심는 이유는 등급을 갈라 보기 위해서다. 기동이 만들어 준 계정 하나에 기대면
 * "VIEWER는 쓸 수 없다"를 확인할 자리가 없다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminNoticeE2ETest {

    /** 마이크로초까지만 적는 {@code timestamptz}와 견주려고 잘라 둔다. 나노초를 보내면 되읽은 값과 갈린다. */
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    private static final Instant TOMORROW = NOW.plus(1, ChronoUnit.DAYS);

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TokenIssuer tokenIssuer;

    @Autowired
    private AdminTokenIssuer adminTokens;

    private final ObjectMapper json = new ObjectMapper();

    private UUID operatorId;
    private String operator;
    private String viewer;

    /**
     * 계정을 시험마다 새로 만든다. 이메일을 고정하면 두 번째 시험이 유일 인덱스에 걸리고, 그것을
     * 피하려고 앞서 심은 것을 지우면 이 컨테이너를 나눠 쓰는 다른 시험의 행까지 함께 지운다.
     */
    @BeforeEach
    void setUp() {
        String operatorEmail = "notice-operator-" + UUID.randomUUID() + "@omnime.test";
        operatorId = newAdmin(operatorEmail, AdminRole.OPERATOR);
        operator = adminToken(operatorId, operatorEmail, AdminRole.OPERATOR);

        String viewerEmail = "notice-viewer-" + UUID.randomUUID() + "@omnime.test";
        UUID viewerId = newAdmin(viewerEmail, AdminRole.VIEWER);
        viewer = adminToken(viewerId, viewerEmail, AdminRole.VIEWER);
    }

    @Test
    @DisplayName("쓰면 201과 상세가 돌아오고 PUBLISH_NOTICE가 남는다")
    void writingAnswersTheDetailAndIsRecorded() throws Exception {
        ResponseEntity<String> created = write("점검 안내", "오늘 새벽 2시부터 30분간", false, NOW);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode detail = json.readTree(created.getBody());
        assertThat(detail.get("title").asText()).isEqualTo("점검 안내");
        assertThat(detail.get("content").asText()).isEqualTo("오늘 새벽 2시부터 30분간");
        assertThat(detail.get("pinned").asBoolean()).isFalse();
        assertThat(Instant.parse(detail.get("publishedAt").asText())).isEqualTo(NOW);
        assertThat(detail.hasNonNull("createdAt")).isTrue();
        assertThat(auditActionsOf(operatorId)).containsExactly("PUBLISH_NOTICE");
    }

    /**
     * <b>예약한 공지는 콘솔에만 보인다.</b> 발행 시각을 앞으로 두는 것이 곧 예약이라, 콘솔이 그것을
     * 감추면 고칠 방법이 없고 앱이 그것을 보이면 예약이라는 것이 없어진다. 두 목록을 한 자리에서
     * 견주는 이유가 이것이다.
     */
    @Test
    @DisplayName("예약한 공지가 콘솔 목록에는 있고 사용자 목록에는 없다")
    void aScheduledNoticeIsVisibleToTheConsoleOnly() throws Exception {
        UUID scheduled = idOf(write("예약 공지", "내일 올라간다", false, TOMORROW));

        assertThat(rowOf(adminGet("/admin/v1/notices?page=0&size=100", operator), scheduled))
                .isNotNull();
        assertThat(idsOf(http.getForEntity("/v1/notices?page=0&size=100", String.class)))
                .doesNotContain(scheduled.toString());
    }

    /** 목록 한 줄에는 본문이 없다. 목록은 "무엇이 올라가 있나"까지만 답한다. */
    @Test
    void theListCarriesNoContent() throws Exception {
        UUID id = idOf(write("점검 안내", "아무에게도 실릴 필요가 없는 본문", false, NOW));

        JsonNode row = rowOf(adminGet("/admin/v1/notices?page=0&size=100", operator), id);

        assertThat(row.has("content")).isFalse();
        assertThat(row.get("title").asText()).isEqualTo("점검 안내");
    }

    @Test
    @DisplayName("제목만 고치면 본문과 발행 시각은 그대로다")
    void editingLeavesTheFieldsThatWereNotSentAlone() throws Exception {
        UUID id = idOf(write("원래 제목", "원래 본문", true, NOW));

        ResponseEntity<String> edited = patch(id, operator, """
                {"title":"고친 제목"}
                """);

        assertThat(edited.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode detail = json.readTree(edited.getBody());
        assertThat(detail.get("title").asText()).isEqualTo("고친 제목");
        assertThat(detail.get("content").asText()).isEqualTo("원래 본문");
        assertThat(detail.get("pinned").asBoolean()).isTrue();
        assertThat(Instant.parse(detail.get("publishedAt").asText())).isEqualTo(NOW);
        assertThat(auditActionsOf(operatorId)).containsExactly("PUBLISH_NOTICE", "EDIT_NOTICE");
    }

    /**
     * <b>{@code false}는 "안 보냈다"가 아니라 값이다.</b> 저장소가 그 둘을 가르지 못하면 고정을
     * 내리는 수정만 조용히 먹히지 않아, 운영자는 저장을 누르고도 공지가 계속 맨 위에 있는 것을 본다.
     */
    @Test
    @DisplayName("고정을 false로 내리는 수정이 먹힌다")
    void unpinsWhenPinnedIsSentAsFalse() throws Exception {
        UUID id = idOf(write("고정 공지", "본문", true, NOW));

        ResponseEntity<String> edited = patch(id, operator, """
                {"pinned":false}
                """);

        assertThat(json.readTree(edited.getBody()).get("pinned").asBoolean()).isFalse();
    }

    /** 바꿀 것을 하나도 주지 않은 수정은 요청 자체가 비어 있는 것이다. 값을 채우면 통과하므로 400이다. */
    @Test
    @DisplayName("빈 수정은 400이고 기록도 남지 않는다")
    void anEditThatChangesNothingIsRejected() throws Exception {
        UUID id = idOf(write("제목", "본문", false, NOW));

        assertThat(patch(id, operator, "{}").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(auditActionsOf(operatorId)).containsExactly("PUBLISH_NOTICE");
    }

    @Test
    @DisplayName("지우면 204이고 다시 열면 404, DELETE_NOTICE가 남는다")
    void deletingLeavesNothingButTheRecord() throws Exception {
        UUID id = idOf(write("지울 공지", "본문", false, NOW));

        assertThat(delete(id, operator).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(adminGet("/admin/v1/notices/" + id, operator).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(auditActionsOf(operatorId)).containsExactly("PUBLISH_NOTICE", "DELETE_NOTICE");
    }

    /** 없는 것을 지워 달라는 요청은 404다. 조용히 성공으로 답하면 운영자는 지웠다고 믿는다. */
    @Test
    void deletingWhatIsNotThereIsNotFound() {
        assertThat(delete(UUID.randomUUID(), operator).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("없는 공지는 상세도 수정도 404")
    void aNoticeThatIsNotThereIsNotFound() {
        UUID missing = UUID.randomUUID();

        assertThat(adminGet("/admin/v1/notices/" + missing, operator).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(patch(missing, operator, """
                        {"title":"고친 제목"}
                        """)
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    /**
     * <b>콘솔이 화면에서 가려 둔 선을 서버도 지킨다.</b> 서버가 느슨하면 그 가림은 아무것도 막지
     * 못한다 — 콘솔을 거치지 않고 부르면 그만이기 때문이다.
     */
    @Test
    @DisplayName("VIEWER는 읽을 수만 있다")
    void aViewerCanOnlyRead() throws Exception {
        UUID id = idOf(write("제목", "본문", false, NOW));

        assertThat(adminGet("/admin/v1/notices?page=0&size=20", viewer).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(adminGet("/admin/v1/notices/" + id, viewer).getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(write(viewer, "VIEWER의 공지", "본문", false, NOW).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(patch(id, viewer, """
                        {"title":"고친 제목"}
                        """)
                        .getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(delete(id, viewer).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    /** 상한 판정은 {@code PageRequest}가 하고 예외 핸들러가 400으로 옮긴다. 사용자용 목록과 같은 경로다. */
    @Test
    void refusesAPageSizeBeyondTheCap() {
        assertThat(adminGet("/admin/v1/notices?page=0&size=1000", operator).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    /** 사용자 액세스 토큰으로는 콘솔이 열리지 않는다. 두 토큰은 audience가 갈려 있다. */
    @Test
    void anAccessTokenDoesNotOpenTheConsole() {
        UUID userId = newUser();

        assertThat(adminGet(
                                "/admin/v1/notices",
                                tokenIssuer.issueAccessToken(userId).value())
                        .getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private ResponseEntity<String> write(String title, String content, boolean pinned, Instant publishedAt) {
        return write(operator, title, content, pinned, publishedAt);
    }

    private ResponseEntity<String> write(
            String token, String title, String content, boolean pinned, Instant publishedAt) {
        String body =
                """
                {"title":"%s","content":"%s","pinned":%s,"publishedAt":"%s"}
                """
                        .formatted(title, content, pinned, publishedAt);
        return http.exchange(
                "/admin/v1/notices", HttpMethod.POST, new HttpEntity<>(body, jsonHeaders(token)), String.class);
    }

    private ResponseEntity<String> patch(UUID noticeId, String token, String body) {
        return http.exchange(
                "/admin/v1/notices/" + noticeId,
                HttpMethod.PATCH,
                new HttpEntity<>(body, jsonHeaders(token)),
                String.class);
    }

    private ResponseEntity<String> delete(UUID noticeId, String token) {
        return http.exchange(
                "/admin/v1/notices/" + noticeId, HttpMethod.DELETE, new HttpEntity<>(bearer(token)), String.class);
    }

    private ResponseEntity<String> adminGet(String path, String token) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(token)), String.class);
    }

    private UUID idOf(ResponseEntity<String> created) throws Exception {
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return UUID.fromString(json.readTree(created.getBody()).get("id").asText());
    }

    /** 이 컨테이너를 다른 시험도 쓰므로 목록의 첫 줄을 짚지 않고 방금 쓴 공지를 찾아낸다. */
    private JsonNode rowOf(ResponseEntity<String> response, UUID noticeId) throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        for (JsonNode row : json.readTree(response.getBody()).get("content")) {
            if (noticeId.toString().equals(row.get("id").asText())) {
                return row;
            }
        }
        throw new AssertionError("the notice is not in the list: " + noticeId);
    }

    private List<String> idsOf(ResponseEntity<String> response) throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<String> ids = new java.util.ArrayList<>();
        for (JsonNode row : json.readTree(response.getBody()).get("content")) {
            ids.add(row.get("id").asText());
        }
        return ids;
    }

    private List<String> auditActionsOf(UUID adminId) {
        return jdbc.queryForList(
                "SELECT action FROM admin_audit_logs WHERE admin_id = ? ORDER BY created_at, id",
                String.class,
                adminId);
    }

    private static HttpHeaders jsonHeaders(String token) {
        HttpHeaders headers = bearer(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    /**
     * 관리자를 표에 심고 그 id로 토큰을 만든다. 토큰만 만들면 {@code AuthorizeAdminAccess}가 요청마다
     * 다시 읽는 계정이 없어 403이 된다 — 그 다시 읽기가 이 콘솔의 방어이므로 우회하지 않는다.
     */
    private UUID newAdmin(String email, AdminRole role) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, 'ACTIVE')",
                id,
                email,
                role.name());
        return id;
    }

    private String adminToken(UUID adminId, String email, AdminRole role) {
        return adminTokens
                .issue(new Admin(adminId, email, "x", role, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "e2e-" + id.toString().substring(0, 8));
        return id;
    }
}
