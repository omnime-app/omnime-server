package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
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
 * 콘솔의 문의 처리를 <b>실제 HTTP · 실제 Postgres</b>로 두드린다. 사용자가 문의를 넣는 것부터
 * 관리자가 답하는 것까지 한 줄로 이어 보므로, 계약이 어긋나면 응답 JSON에서 바로 드러난다.
 *
 * <p>여기서 못 박는 것은 <b>응답에 무엇이 없는가</b>다 — 목록에 본문이 없고, 상세의 연락처가 가려져
 * 있다. 둘 다 "값이 비었는가"가 아니라 <b>키가 아예 없는가·원문이 아닌가</b>로 본다. 응답 record만
 * 보면 맞아 보여도, 직렬화를 거친 실제 바이트가 계약이다.
 *
 * <p>관리자를 직접 심는 이유는 등급을 갈라 보기 위해서다. 기동이 만들어 준 OWNER 하나에 기대면
 * "VIEWER는 답할 수 없다"를 확인할 자리가 없다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminInquiryE2ETest {

    private static final String ANSWER = "앱을 최신으로 올려 주세요";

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

    private UUID userId;
    private UUID operatorId;
    private String operatorEmail;
    private String operator;
    private String viewer;

    /**
     * 계정을 시험마다 새로 만든다. 이름을 고정하면 두 번째 시험이 유일 인덱스에 걸리고, 그것을
     * 피하려고 앞서 심은 것을 지우면 이 컨테이너를 나눠 쓰는 다른 시험의 행까지 함께 지운다.
     */
    @BeforeEach
    void setUp() {
        userId = newUser();
        operatorEmail = "operator-" + UUID.randomUUID() + "@omnime.test";
        operatorId = newAdmin(operatorEmail, AdminRole.OPERATOR);
        operator = adminToken(operatorId, operatorEmail, AdminRole.OPERATOR);

        String viewerEmail = "viewer-" + UUID.randomUUID() + "@omnime.test";
        UUID viewerId = newAdmin(viewerEmail, AdminRole.VIEWER);
        viewer = adminToken(viewerId, viewerEmail, AdminRole.VIEWER);
    }

    /**
     * <b>목록에 본문이 없다.</b> 목록을 여는 것만으로 전 문의의 내용이 브라우저에 내려오면, 누가
     * 무엇을 열어 봤는지 적어 둔 감사 로그가 아무것도 증명하지 못한다. 연락처도 같은 이유로 없다.
     */
    @Test
    @DisplayName("목록은 본문도 연락처도 내려보내지 않는다")
    void theListCarriesNeitherContentNorContact() throws Exception {
        UUID inquiryId = submitInquiry("로그인이 안 됩니다", "카카오로 로그인하면 튕깁니다", "jaeychoi@gmail.com");

        JsonNode row = rowOf(adminGet("/admin/v1/inquiries?status=RECEIVED&size=30", operator), inquiryId);

        assertThat(row.has("content")).isFalse();
        assertThat(row.has("contactEmail")).isFalse();
        assertThat(row.get("status").asText()).isEqualTo("RECEIVED");
        assertThat(row.get("title").asText()).isEqualTo("로그인이 안 됩니다");
        assertThat(row.get("userNickname").asText()).isNotBlank();
        assertThat(row.hasNonNull("answeredAt")).isFalse();
    }

    /** 목록은 감사 로그를 남기지 않는다. 페이지를 넘길 때마다 쌓이면 정작 열람 기록이 묻힌다. */
    @Test
    void listingLeavesNoAuditTrail() {
        submitInquiry("제목", "본문", null);

        adminGet("/admin/v1/inquiries?size=30", operator);

        assertThat(auditActionsOf(operatorId)).isEmpty();
    }

    /**
     * <b>연락처는 서버가 가려서 보낸다.</b> 원문을 내려보내고 화면에서 가리면 네트워크 탭에 원문이
     * 그대로 남는다.
     */
    @Test
    @DisplayName("상세의 연락처는 가려져 나오고 본문은 실린다")
    void theDetailMasksTheContactEmail() throws Exception {
        UUID inquiryId = submitInquiry("로그인이 안 됩니다", "카카오로 로그인하면 튕깁니다", "jaeychoi@gmail.com");

        JsonNode detail = json.readTree(
                adminGet("/admin/v1/inquiries/" + inquiryId, operator).getBody());

        assertThat(detail.get("contactEmail").asText()).isEqualTo("ja****@gmail.com");
        assertThat(detail.get("content").asText()).isEqualTo("카카오로 로그인하면 튕깁니다");
        assertThat(detail.get("user").get("id").asText()).isEqualTo(userId.toString());
    }

    /** 사용자가 쓴 글을 실제로 읽은 순간이다. 목록이 본문을 감추는 것과 이 기록은 한 쌍이다. */
    @Test
    @DisplayName("상세를 열면 VIEW_INQUIRY가 남는다")
    void openingTheDetailIsRecorded() {
        UUID inquiryId = submitInquiry("제목", "본문", null);

        adminGet("/admin/v1/inquiries/" + inquiryId, operator);

        assertThat(auditActionsOf(operatorId)).containsExactly("VIEW_INQUIRY");
    }

    @Test
    @DisplayName("답변이 반영된 상세가 돌아오고 ANSWER_INQUIRY가 남는다")
    void answeringWritesTheAnswerAndRecordsIt() throws Exception {
        UUID inquiryId = submitInquiry("제목", "본문", null);

        ResponseEntity<String> answered = answer(inquiryId, operator, ANSWER);

        assertThat(answered.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode detail = json.readTree(answered.getBody());
        assertThat(detail.get("status").asText()).isEqualTo("ANSWERED");
        assertThat(detail.get("answer").asText()).isEqualTo(ANSWER);
        assertThat(detail.get("answeredByEmail").asText()).isEqualTo(operatorEmail);
        assertThat(detail.hasNonNull("answeredAt")).isTrue();
        assertThat(auditActionsOf(operatorId)).containsExactly("ANSWER_INQUIRY");
    }

    /**
     * <b>두 번 답할 수 없다.</b> 답변은 사용자에게 이미 나간 글이라, 고치면 사용자가 받은 것과 기록에
     * 남은 것이 갈린다. 요청이 잘못된 것이 아니라 지금 상태와 부딪힌 것이므로 409다.
     */
    @Test
    @DisplayName("이미 답한 문의에 다시 답하면 409")
    void answeringTwiceConflicts() throws Exception {
        UUID inquiryId = submitInquiry("제목", "본문", null);
        answer(inquiryId, operator, ANSWER);

        ResponseEntity<String> second = answer(inquiryId, operator, "다시 답합니다");

        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        JsonNode detail = json.readTree(
                adminGet("/admin/v1/inquiries/" + inquiryId, operator).getBody());
        assertThat(detail.get("answer").asText()).isEqualTo(ANSWER);
    }

    /** 지표를 보라고 만든 계정이 사용자에게 나가는 글을 쓸 수 있으면 안 된다. */
    @Test
    @DisplayName("VIEWER는 답할 수 없다")
    void aViewerCannotAnswer() {
        UUID inquiryId = submitInquiry("제목", "본문", null);

        assertThat(answer(inquiryId, viewer, ANSWER).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("없는 문의는 404")
    void anInquiryThatIsNotThereIsNotFound() {
        assertThat(adminGet("/admin/v1/inquiries/" + UUID.randomUUID(), operator)
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    /** 사용자 액세스 토큰으로는 콘솔이 열리지 않는다. 두 토큰은 audience가 갈려 있다. */
    @Test
    void anAccessTokenDoesNotOpenTheConsole() {
        assertThat(adminGet(
                                "/admin/v1/inquiries",
                                tokenIssuer.issueAccessToken(userId).value())
                        .getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private UUID submitInquiry(String title, String content, String contactEmail) {
        HttpHeaders headers = bearer(tokenIssuer.issueAccessToken(userId).value());
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = contactEmail == null
                ? """
                {"category":"ACCOUNT","title":"%s","content":"%s"}
                """
                        .formatted(title, content)
                : """
                {"category":"ACCOUNT","title":"%s","content":"%s","contactEmail":"%s"}
                """
                        .formatted(title, content, contactEmail);

        ResponseEntity<String> created =
                http.exchange("/v1/inquiries", HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        try {
            return UUID.fromString(json.readTree(created.getBody()).get("id").asText());
        } catch (Exception unreadable) {
            throw new IllegalStateException(unreadable);
        }
    }

    private ResponseEntity<String> adminGet(String path, String token) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(token)), String.class);
    }

    private ResponseEntity<String> answer(UUID inquiryId, String token, String answer) {
        HttpHeaders headers = bearer(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = """
                {"answer":"%s"}
                """.formatted(answer);
        return http.exchange(
                "/admin/v1/inquiries/" + inquiryId + "/answer",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                String.class);
    }

    /** 이 컨테이너를 다른 시험도 쓰므로 목록의 첫 줄을 짚지 않고 방금 넣은 문의를 찾아낸다. */
    private JsonNode rowOf(ResponseEntity<String> response, UUID inquiryId) throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        for (JsonNode row : json.readTree(response.getBody()).get("content")) {
            if (inquiryId.toString().equals(row.get("id").asText())) {
                return row;
            }
        }
        throw new AssertionError("the inquiry is not in the list: " + inquiryId);
    }

    private List<String> auditActionsOf(UUID adminId) {
        return jdbc.queryForList(
                "SELECT action FROM admin_audit_logs WHERE admin_id = ? ORDER BY created_at", String.class, adminId);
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
