package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseProposal;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.investigate.Evidence;
import com.jaeychoi.omnime.domain.support.investigate.Investigation;
import com.jaeychoi.omnime.domain.support.investigate.UserGuidance;

/**
 * 콘솔의 운영 채널 화면과 문의·신고 상세의 운영 건 칸을 <b>실제 HTTP · 실제 Postgres</b>로 두드린다. 운영 건은 운영 쪽이 쓰는 포트
 * ({@link SupportCases})로 심는다 — 조사 결과의 저장 모양이 바뀌면 콘솔이 읽는 칸이 비는 것을 여기서 잡는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminOpsE2ETest {

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MILLIS);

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

    @Autowired
    private SupportCases supportCases;

    private final ObjectMapper json = new ObjectMapper();

    private UUID operatorId;
    private String operatorEmail;
    private String operator;
    private UUID ownerId;
    private String owner;
    private UUID viewerId;
    private String viewer;

    @BeforeEach
    void setUp() {
        operatorEmail = "operator-" + UUID.randomUUID() + "@omnime.test";
        operatorId = newAdmin(operatorEmail, AdminRole.OPERATOR, "ACTIVE");
        operator = adminToken(operatorId, operatorEmail, AdminRole.OPERATOR);

        String ownerEmail = "owner-" + UUID.randomUUID() + "@omnime.test";
        ownerId = newAdmin(ownerEmail, AdminRole.OWNER, "ACTIVE");
        owner = adminToken(ownerId, ownerEmail, AdminRole.OWNER);

        String viewerEmail = "viewer-" + UUID.randomUUID() + "@omnime.test";
        viewerId = newAdmin(viewerEmail, AdminRole.VIEWER, "ACTIVE");
        viewer = adminToken(viewerId, viewerEmail, AdminRole.VIEWER);
    }

    @Test
    @DisplayName("운영 채널 짝은 OPERATOR·OWNER가 다루고 VIEWER는 셋 다 403")
    void operatorsAndOwnersManageLinksButViewersCannot() {
        assertThat(get("/admin/v1/ops/operators", operator).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get("/admin/v1/ops/operators", owner).getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(put(operatorId, ref(), operator).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(delete(operatorId, operator).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(get("/admin/v1/ops/operators", viewer).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(put(operatorId, ref(), viewer).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(delete(operatorId, viewer).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM ops_operators WHERE admin_id = ?", Integer.class, operatorId))
                .isZero();
    }

    @Test
    @DisplayName("목록은 활성 OPERATOR·OWNER와 짝(없으면 null)이고 VIEWER·정지된 관리자는 없다")
    void theListShowsEligibleAdminsWithTheirLinks() throws Exception {
        UUID suspended = newAdmin("gone-" + UUID.randomUUID() + "@omnime.test", AdminRole.OWNER, "SUSPENDED");
        String ref = ref();
        put(ownerId, ref, operator);

        JsonNode rows = json.readTree(get("/admin/v1/ops/operators", owner).getBody());

        List<String> ids = new ArrayList<>();
        rows.forEach(row -> ids.add(row.get("adminId").asText()));
        assertThat(ids)
                .contains(operatorId.toString(), ownerId.toString())
                .doesNotContain(viewerId.toString(), suspended.toString());
        JsonNode mine = rowOf(rows, ownerId);
        assertThat(mine.get("role").asText()).isEqualTo("OWNER");
        assertThat(mine.get("channelUserRef").asText()).isEqualTo(ref);
        assertThat(mine.hasNonNull("linkedAt")).isTrue();
        JsonNode unlinked = rowOf(rows, operatorId);
        assertThat(unlinked.get("email").asText()).isEqualTo(operatorEmail);
        assertThat(unlinked.has("channelUserRef")).isTrue();
        assertThat(unlinked.get("channelUserRef").isNull()).isTrue();
        assertThat(unlinked.get("linkedAt").isNull()).isTrue();
    }

    @Test
    @DisplayName("맺고 바꾸고 풀 때마다 감사 로그가 남고, 짝이 없으면 풀기는 404")
    void linkReplaceAndUnlinkAreAudited() throws Exception {
        String first = ref();
        String second = ref();

        ResponseEntity<String> linked = put(operatorId, first, owner);
        assertThat(linked.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(linked.getBody()).get("channelUserRef").asText())
                .isEqualTo(first);

        assertThat(put(operatorId, second, owner).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jdbc.queryForList(
                        "SELECT channel_user_ref FROM ops_operators WHERE admin_id = ?", String.class, operatorId))
                .containsExactly(second);

        assertThat(delete(operatorId, owner).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        ResponseEntity<String> again = delete(operatorId, owner);
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(codeOf(again)).isEqualTo("OPS_OPERATOR_NOT_LINKED");

        assertThat(jdbc.queryForList(
                        "SELECT action || ' ' || target_id || ' ' || detail FROM admin_audit_logs WHERE admin_id = ? ORDER BY created_at",
                        String.class,
                        ownerId))
                .containsExactly(
                        "LINK_OPS_OPERATOR " + operatorId + " channelUserRef=" + first,
                        "LINK_OPS_OPERATOR " + operatorId + " channelUserRef=" + second,
                        "UNLINK_OPS_OPERATOR " + operatorId + " channelUserRef=" + second);
    }

    @Test
    @DisplayName("다른 관리자에게 있는 id는 409, 모양이 틀린 id는 400, 맺을 수 없는 관리자는 400·404")
    void rejectsTakenMalformedAndIneligible() throws Exception {
        String ref = ref();
        put(ownerId, ref, owner);

        ResponseEntity<String> taken = put(operatorId, ref, owner);
        assertThat(taken.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(codeOf(taken)).isEqualTo("OPS_CHANNEL_USER_TAKEN");

        for (String bad : List.of("1234567890123456", "123456789012345678901", "jaey#1234", "12345678901234567a")) {
            ResponseEntity<String> malformed = put(operatorId, bad, owner);
            assertThat(malformed.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(codeOf(malformed)).isEqualTo("OPS_CHANNEL_USER_INVALID");
        }

        ResponseEntity<String> ineligible = put(viewerId, ref(), owner);
        assertThat(ineligible.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(codeOf(ineligible)).isEqualTo("OPS_ADMIN_NOT_ELIGIBLE");

        ResponseEntity<String> missing = put(UUID.randomUUID(), ref(), owner);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(codeOf(missing)).isEqualTo("ADMIN_NOT_FOUND");

        assertThat(jdbc.queryForList(
                        "SELECT channel_user_ref FROM ops_operators WHERE admin_id = ?", String.class, operatorId))
                .isEmpty();
    }

    @Test
    @DisplayName("워커 표 — VIEWER도 보고, 아는 워커는 기록 전에도 줄이 서며, 지금 없는 워커의 옛 줄은 running=false")
    void theWorkerTableListsKnownWorkersAndPastRows() throws Exception {
        jdbc.update("DELETE FROM worker_runs WHERE worker_name = 'RetiredWorker.run'");
        jdbc.update(
                """
                INSERT INTO worker_runs (worker_name, kind, started_at, finished_at, outcome, processed, updated_at)
                VALUES ('RetiredWorker.run', 'SCHEDULED', now(), now(), 'OK', 3, now())
                """);

        ResponseEntity<String> response = get("/admin/v1/ops/workers", viewer);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode board = json.readTree(response.getBody());
        assertThat(board.hasNonNull("readAt")).isTrue();
        JsonNode stream = null;
        JsonNode retired = null;
        for (JsonNode row : board.get("workers")) {
            if (row.get("name").asText().equals("InboundStream.discord")) {
                stream = row;
            }
            if (row.get("name").asText().equals("RetiredWorker.run")) {
                retired = row;
            }
        }
        // 워커를 끈 프로필이라 정기 작업은 없고, 상시 연결(꺼져 있어 IDLE)은 안다.
        assertThat(stream).isNotNull();
        assertThat(stream.get("kind").asText()).isEqualTo("RESIDENT");
        assertThat(stream.get("running").asBoolean()).isTrue();
        assertThat(retired).isNotNull();
        assertThat(retired.get("recorded").asBoolean()).isTrue();
        assertThat(retired.get("running").asBoolean()).isFalse();
        assertThat(retired.get("outcome").asText()).isEqualTo("OK");
        assertThat(retired.get("processed").asInt()).isEqualTo(3);
        assertThat(retired.get("recentFailures").isArray()).isTrue();
    }

    @Test
    @DisplayName("큐 목록 — VIEWER도 보고, 모르는 상태는 400, 글 칸은 없다")
    void theQueueListsAreOpenToViewers() throws Exception {
        UUID userId = newUser();
        UUID jobId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO interpretation_jobs (id, user_id, input_source, status, queued_at, last_error)
                VALUES (?, ?, 'TEXT', 'PENDING', now() - interval '100 days', 'secret detail')
                """,
                jobId,
                userId);

        ResponseEntity<String> jobs = get("/admin/v1/ops/queues/interpretation-jobs?status=PENDING", viewer);

        assertThat(jobs.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode page = json.readTree(jobs.getBody());
        assertThat(page.get("limit").asInt()).isEqualTo(50);
        JsonNode first = page.get("rows").get(0);
        assertThat(first.get("id").asText()).isEqualTo(jobId.toString());
        assertThat(first.has("lastError")).isFalse();
        assertThat(jobs.getBody()).doesNotContain("secret detail");
        for (String path : List.of(
                "/admin/v1/ops/queues/interpretation-jobs/failures",
                "/admin/v1/ops/queues/roster-solve-runs",
                "/admin/v1/ops/queues/support-cases",
                "/admin/v1/ops/queues/marketing-push")) {
            assertThat(get(path, viewer).getStatusCode()).as(path).isEqualTo(HttpStatus.OK);
        }
        assertThat(get("/admin/v1/ops/queues/interpretation-jobs?status=DONE", viewer)
                        .getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        jdbc.update("DELETE FROM interpretation_jobs WHERE id = ?", jobId);
    }

    @Test
    @DisplayName("처리함 — 문의·신고 운영 건이 한 목록에, 커서로 넘기고, 글은 싣지 않는다")
    void theInboxListsCasesWithoutTheirText() throws Exception {
        UUID userId = newUser();
        UUID inquiryId = newInquiry(userId);
        UUID caseId = UUID.randomUUID();
        supportCases.open(new SupportCase(
                caseId,
                CaseKind.INQUIRY,
                Optional.of(inquiryId),
                Optional.empty(),
                userId,
                CaseState.TRIAGING,
                0,
                CaseTopic.UNKNOWN,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                NOW));
        supportCases.completeTriage(
                caseId,
                CaseState.AWAITING,
                CaseTopic.BUG,
                Optional.of("판단 까닭"),
                Optional.of(new CaseProposal.SendReply()),
                Optional.of("확인 글"),
                Optional.of("무시 글"),
                NOW.plusSeconds(10));

        JsonNode found = null;
        String cursor = "";
        for (int pages = 0; pages < 50 && found == null; pages++) {
            ResponseEntity<String> response =
                    get("/admin/v1/inbox?state=AWAITING&kind=INQUIRY&size=50&cursor=" + cursor, viewer);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).doesNotContain("판단 까닭", "확인 글", "제목");
            JsonNode page = json.readTree(response.getBody());
            for (JsonNode item : page.get("content")) {
                if (item.get("caseId").asText().equals(caseId.toString())) {
                    found = item;
                }
            }
            if (!page.get("hasNext").asBoolean()) {
                break;
            }
            cursor = page.get("nextCursor").asText();
        }

        assertThat(found).isNotNull();
        assertThat(found.get("inquiryId").asText()).isEqualTo(inquiryId.toString());
        assertThat(found.get("inquiryCategory").asText()).isEqualTo("BUG");
        assertThat(found.get("topic").asText()).isEqualTo("BUG");
        assertThat(found.get("opsPost").asText()).isEqualTo("NOT_ATTEMPTED");
        assertThat(found.get("autoReplyNeedsReview").asBoolean()).isFalse();
        assertThat(found.has("waitedSeconds")).isTrue();
        assertThat(get("/admin/v1/inbox?view=CLOSED", viewer).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get("/admin/v1/inbox?state=LOST", viewer).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("문의의 운영 건 — 판단·제안·중간 안내·조사가 실리고 VIEWER도 본다(문의 상세와 같은 등급)")
    void theInquiryCaseCarriesWhatIsStored() throws Exception {
        UUID userId = newUser();
        UUID inquiryId = newInquiry(userId);
        UUID caseId = UUID.randomUUID();
        assertThat(supportCases.open(new SupportCase(
                        caseId,
                        CaseKind.INQUIRY,
                        Optional.of(inquiryId),
                        Optional.empty(),
                        userId,
                        CaseState.TRIAGING,
                        0,
                        CaseTopic.UNKNOWN,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        0,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        NOW)))
                .isTrue();
        supportCases.completeTriage(
                caseId,
                CaseState.AWAITING,
                CaseTopic.BUG,
                Optional.of("도움말에 없는 질문"),
                Optional.of(new CaseProposal.SendReply()),
                Optional.of("확인 글"),
                Optional.of("무시 글"),
                NOW.plusSeconds(10));
        assertThat(supportCases.recordProgressNote(caseId, "살펴보고 있습니다", operatorId, NOW.plusSeconds(20), 3))
                .isTrue();
        supportCases.recordInvestigation(
                caseId,
                new Investigation(
                        Investigation.Outcome.CONFIRMED,
                        List.of(new Investigation.Finding(List.of("e1"), "구글 토큰 갱신 실패")),
                        List.of("기기 쪽 기록 없음"),
                        List.of(new Evidence("e1", "log", Optional.of(NOW), "refresh failed")),
                        0,
                        UserGuidance.RECONNECT_CALENDAR),
                NOW.plusSeconds(30));

        assertThat(get("/admin/v1/inquiries/" + inquiryId, viewer).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        ResponseEntity<String> response = get("/admin/v1/inquiries/" + inquiryId + "/support-case", viewer);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode view = json.readTree(response.getBody());
        assertThat(view.get("id").asText()).isEqualTo(caseId.toString());
        assertThat(view.get("kind").asText()).isEqualTo("INQUIRY");
        assertThat(view.get("state").asText()).isEqualTo("AWAITING");
        assertThat(view.get("topic").asText()).isEqualTo("BUG");
        assertThat(view.get("opsReason").asText()).isEqualTo("도움말에 없는 질문");
        assertThat(view.get("proposal").get("kind").asText()).isEqualTo("SEND_REPLY");
        assertThat(view.get("replyOnConfirm").asText()).isEqualTo("확인 글");
        assertThat(view.get("decision").isNull()).isTrue();
        JsonNode note = view.get("progressNotes").get(0);
        assertThat(note.get("body").asText()).isEqualTo("살펴보고 있습니다");
        assertThat(note.get("sentByEmail").asText()).isEqualTo(operatorEmail);
        JsonNode investigation = view.get("investigations").get(0);
        assertThat(investigation.get("outcome").asText()).isEqualTo("CONFIRMED");
        assertThat(investigation.get("guidance").asText()).isEqualTo("RECONNECT_CALENDAR");
        assertThat(investigation
                        .get("findings")
                        .get(0)
                        .get("evidenceIds")
                        .get(0)
                        .asText())
                .isEqualTo("e1");
        assertThat(investigation.get("findings").get(0).get("statement").asText())
                .isEqualTo("구글 토큰 갱신 실패");
        assertThat(investigation.get("gaps").get(0).asText()).isEqualTo("기기 쪽 기록 없음");
        assertThat(investigation.get("evidence").get(0).get("text").asText()).isEqualTo("refresh failed");
        assertThat(view.has("version")).isFalse();
        assertThat(view.has("opsMessageRef")).isFalse();
    }

    @Test
    @DisplayName("운영 건이 없는 문의·신고는 404 SUPPORT_CASE_NOT_FOUND")
    void noCaseIsNotFound() throws Exception {
        UUID userId = newUser();

        ResponseEntity<String> inquiry = get("/admin/v1/inquiries/" + newInquiry(userId) + "/support-case", viewer);
        ResponseEntity<String> report =
                get("/admin/v1/reports/" + newReport(userId, newUser()) + "/support-case", viewer);

        assertThat(inquiry.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(codeOf(inquiry)).isEqualTo("SUPPORT_CASE_NOT_FOUND");
        assertThat(report.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(codeOf(report)).isEqualTo("SUPPORT_CASE_NOT_FOUND");
    }

    @Test
    @DisplayName("처리 대기 신고는 그 대상의 열린 건을 본다 — 신고 상세와 같은 등급(VIEWER 이상)")
    void aPendingReportSeesItsTargetsOpenCase() throws Exception {
        UUID userId = newUser();
        UUID target = newUser();
        UUID reportId = newReport(userId, target);
        UUID caseId = UUID.randomUUID();
        supportCases.open(new SupportCase(
                caseId,
                CaseKind.REPORT,
                Optional.empty(),
                Optional.of(new SupportCase.ReportTarget("USER", target)),
                userId,
                CaseState.AWAITING,
                0,
                CaseTopic.REPORT,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                NOW));

        assertThat(get("/admin/v1/reports/" + reportId, viewer).getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<String> response = get("/admin/v1/reports/" + reportId + "/support-case", viewer);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode view = json.readTree(response.getBody());
        assertThat(view.get("id").asText()).isEqualTo(caseId.toString());
        assertThat(view.get("kind").asText()).isEqualTo("REPORT");
        assertThat(view.get("targetType").asText()).isEqualTo("USER");
        assertThat(view.get("targetId").asText()).isEqualTo(target.toString());
    }

    private ResponseEntity<String> get(String path, String token) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(token)), String.class);
    }

    private ResponseEntity<String> put(UUID adminId, String channelUserRef, String token) {
        HttpHeaders headers = bearer(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(
                "/admin/v1/ops/operators/" + adminId,
                HttpMethod.PUT,
                new HttpEntity<>("{\"channelUserRef\":\"" + channelUserRef + "\"}", headers),
                String.class);
    }

    private ResponseEntity<String> delete(UUID adminId, String token) {
        return http.exchange(
                "/admin/v1/ops/operators/" + adminId, HttpMethod.DELETE, new HttpEntity<>(bearer(token)), String.class);
    }

    private String codeOf(ResponseEntity<String> response) throws Exception {
        return json.readTree(response.getBody()).path("code").asText();
    }

    private static JsonNode rowOf(JsonNode rows, UUID adminId) {
        for (JsonNode row : rows) {
            if (adminId.toString().equals(row.get("adminId").asText())) {
                return row;
            }
        }
        throw new AssertionError("the admin is not in the list: " + adminId);
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    /** 컨테이너를 나눠 쓰므로 시험마다 겹치지 않는 18자리 id를 만든다. */
    private static String ref() {
        return String.valueOf(100_000_000_000_000_000L
                + Math.floorMod(UUID.randomUUID().getMostSignificantBits(), 800_000_000_000_000_000L));
    }

    private UUID newAdmin(String email, AdminRole role, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, ?)",
                id,
                email,
                role.name(),
                status);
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

    private UUID newInquiry(UUID userId) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO inquiries (id, user_id, category, title, content) VALUES (?, ?, 'BUG', '제목', '내용')",
                id,
                userId);
        return id;
    }

    private UUID newReport(UUID reporter, UUID target) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO reports (id, reporter_id, target_type, target_id, subject_user_id, reason, status, created_at)
                VALUES (?, ?, 'USER', ?, ?, 'SPAM', 'PENDING', now())
                """,
                id,
                reporter,
                target,
                target);
        return id;
    }
}
