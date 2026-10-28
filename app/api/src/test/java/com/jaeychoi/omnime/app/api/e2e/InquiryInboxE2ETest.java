package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;

/**
 * <b>문의함.</b> 실제 HTTP · 실제 Postgres로 앱에서 문의를 넣고 콘솔에서 답한 뒤 앱이 그것을 읽는다 — 내 것만 보이고, 남의 것은 404, 새것부터
 * 커서로 넘기고, 답이나 중간 안내가 오면 읽지 않은 답이 하나 늘고 상세를 열면 준다. 답이 오면 푸시가 한 번 간다 — 정지된 계정에도. 정지된 계정도 이 길은 열려 있다.
 *
 * <p>응답 모양은 <b>키 목록</b>으로 본다. 앱이 이 계약에 맞춰 만들어지므로, 칸이 하나 늘거나(답한 관리자·연락처) 빠지면 여기서 깨져야 한다.
 */
class InquiryInboxE2ETest extends WithdrawE2ESupport {

    private static final String ANSWER = "1.11.3에서 고쳤어요. 업데이트해 주세요.";

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> users = new ArrayList<>();
    private final List<UUID> admins = new ArrayList<>();

    @Autowired
    private AdminTokenIssuer adminTokens;

    @Autowired
    private RecordingPushGateway pushes;

    private String operator;

    @BeforeEach
    void setUp() {
        operator = admin();
        pushes.clear();
    }

    /** 사람을 먼저 지운다 — 문의가 함께 사라져야 그 문의에 답한 관리자를 지울 수 있다. */
    @AfterEach
    void cleanUp() {
        users.forEach(this::purge);
        admins.forEach(id -> {
            jdbc.update("DELETE FROM admin_audit_logs WHERE admin_id = ?", id);
            jdbc.update("DELETE FROM admins WHERE id = ?", id);
        });
    }

    @Test
    void listsOnlyMyInquiriesNewestFirstInTheAgreedShape() throws Exception {
        UUID me = user();
        UUID someoneElse = user();
        String older = submit(me, "모임 초대가 안 돼요");
        String newer = submit(me, "동기화가 멈춰요");
        submit(someoneElse, "남의 문의");

        JsonNode page = read(me, "/v1/inquiries");

        assertThat(fieldNames(page)).contains("content", "nextCursor", "hasNext");
        assertThat(page.get("hasNext").asBoolean()).isFalse();
        assertThat(page.get("nextCursor").isNull()).isTrue();
        assertThat(ids(page)).containsExactly(newer, older);
        JsonNode row = page.get("content").get(0);
        assertThat(fieldNames(row))
                .containsExactlyInAnyOrder(
                        "id", "category", "title", "status", "createdAt", "answeredAt", "unreadAnswer");
        assertThat(row.get("category").asText()).isEqualTo("BUG");
        assertThat(row.get("title").asText()).isEqualTo("동기화가 멈춰요");
        assertThat(row.get("status").asText()).isEqualTo("RECEIVED");
        assertThat(Instant.parse(row.get("createdAt").asText())).isNotNull();
        assertThat(row.get("answeredAt").isNull()).isTrue();
        assertThat(row.get("unreadAnswer").asBoolean()).isFalse();
    }

    @Test
    void pagesNewestFirstWithTheCursor() throws Exception {
        UUID me = user();
        String first = submit(me, "첫째");
        String second = submit(me, "둘째");
        String third = submit(me, "셋째");

        JsonNode one = read(me, "/v1/inquiries?limit=2");
        assertThat(ids(one)).containsExactly(third, second);
        assertThat(one.get("hasNext").asBoolean()).isTrue();

        JsonNode two =
                read(me, "/v1/inquiries?limit=2&cursor=" + one.get("nextCursor").asText());
        assertThat(ids(two)).containsExactly(first);
        assertThat(two.get("hasNext").asBoolean()).isFalse();
        assertThat(two.get("nextCursor").isNull()).isTrue();
    }

    @Test
    void aLimitBelowOneIsABadRequest() {
        UUID me = user();

        assertThat(get("/v1/inquiries?limit=0", bearer(accessTokenFor(me))).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    /** 남의 문의와 없는 문의는 같은 404다 — 있는지조차 알려 주지 않는다. 남이 열어 봐도 주인의 읽지 않은 답은 그대로다. */
    @Test
    void someoneElsesInquiryIsNotFoundLikeAMissingOne() throws Exception {
        UUID owner = user();
        UUID stranger = user();
        String theirs = submit(owner, "남의 문의");
        answer(theirs);

        ResponseEntity<String> peek = get("/v1/inquiries/" + theirs, bearer(accessTokenFor(stranger)));
        ResponseEntity<String> missing = get("/v1/inquiries/" + UUID.randomUUID(), bearer(accessTokenFor(stranger)));

        assertThat(peek.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(json.readTree(peek.getBody()).get("status").asInt()).isEqualTo(404);
        assertThat(read(owner, "/v1/inquiries/unread-count").get("count").asLong())
                .isEqualTo(1);
    }

    @Test
    void anUnansweredInquiryOpensWithoutAnAnswer() throws Exception {
        UUID me = user();
        String id = submit(me, "Plus 결제 문의");

        JsonNode detail = read(me, "/v1/inquiries/" + id);

        assertThat(fieldNames(detail))
                .containsExactlyInAnyOrder(
                        "id",
                        "category",
                        "title",
                        "content",
                        "status",
                        "createdAt",
                        "answer",
                        "answeredAt",
                        "notes",
                        "answeredDirectly");
        assertThat(detail.get("status").asText()).isEqualTo("RECEIVED");
        assertThat(detail.get("notes").isArray()).isTrue();
        assertThat(detail.get("notes")).isEmpty();
        assertThat(detail.get("answeredDirectly").asBoolean()).isFalse();
        assertThat(detail.get("content").asText()).isEqualTo("본문입니다");
        assertThat(detail.get("answer").isNull()).isTrue();
        assertThat(detail.get("answeredAt").isNull()).isTrue();
    }

    /** 답이 오면 읽지 않은 답이 하나 늘고, 상세를 열면 준다. 답한 관리자와 답장 받을 주소는 상세에도 없다. */
    @Test
    void anAnswerIsUnreadUntilTheDetailIsOpened() throws Exception {
        UUID me = user();
        String id = submit(me, "동기화가 멈춰요");
        assertThat(read(me, "/v1/inquiries/" + id).get("status").asText()).isEqualTo("RECEIVED");
        assertThat(read(me, "/v1/inquiries/unread-count").get("count").asLong()).isZero();

        answer(id);

        assertThat(read(me, "/v1/inquiries/unread-count").get("count").asLong()).isEqualTo(1);
        JsonNode row = read(me, "/v1/inquiries").get("content").get(0);
        assertThat(row.get("status").asText()).isEqualTo("ANSWERED");
        assertThat(row.get("unreadAnswer").asBoolean()).isTrue();
        assertThat(row.hasNonNull("answeredAt")).isTrue();

        JsonNode detail = read(me, "/v1/inquiries/" + id);

        assertThat(detail.get("answer").asText()).isEqualTo(ANSWER);
        assertThat(detail.hasNonNull("answeredAt")).isTrue();
        assertThat(detail.get("answeredDirectly").asBoolean()).isFalse();
        assertThat(detail.toString()).doesNotContain("@omnime.test").doesNotContain("me@example.com");
        assertThat(read(me, "/v1/inquiries/unread-count").get("count").asLong()).isZero();
        assertThat(read(me, "/v1/inquiries")
                        .get("content")
                        .get(0)
                        .get("unreadAnswer")
                        .asBoolean())
                .isFalse();
    }

    /** 중간 안내도 읽지 않은 것이다 — 열면 읽은 것이고(시각은 서버 시계로 맞춘다 — 컨테이너 시계와 어긋나지 않게), 안내는 상세에 오래된 것부터 실린다. 보낸 관리자는 실리지 않는다. */
    @Test
    void aProgressNoteIsUnreadUntilOpenedAndShowsInTheDetail() throws Exception {
        UUID me = user();
        String id = submit(me, "동기화가 멈춰요");
        UUID caseId = caseOf(id, me);
        UUID sender = admins.getFirst();
        jdbc.update(
                "INSERT INTO support_progress_notes (id, case_id, body, sent_by, created_at) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(),
                caseId,
                "확인하고 있어요",
                sender,
                OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(1));

        assertThat(read(me, "/v1/inquiries/unread-count").get("count").asLong()).isEqualTo(1);
        assertThat(read(me, "/v1/inquiries")
                        .get("content")
                        .get(0)
                        .get("unreadAnswer")
                        .asBoolean())
                .isTrue();
        JsonNode detail = read(me, "/v1/inquiries/" + id);

        assertThat(detail.get("notes")).singleElement().satisfies(note -> {
            assertThat(fieldNames(note)).containsExactlyInAnyOrder("body", "createdAt");
            assertThat(note.get("body").asText()).isEqualTo("확인하고 있어요");
        });
        assertThat(detail.toString()).doesNotContain(sender.toString());
        assertThat(read(me, "/v1/inquiries/unread-count").get("count").asLong()).isZero();
    }

    /** 답이 적히면 문의한 사람에게 푸시가 한 번 간다. 다시 답하기는 409이고 두 번째 알림은 없다. */
    @Test
    void anAnswerPushesTheAskerExactlyOnce() throws Exception {
        UUID me = user();
        String id = submit(me, "동기화가 멈춰요");

        answer(id);

        awaitUntil(Duration.ofSeconds(5), () -> !pushes.deliveriesTo(me).isEmpty());
        assertThat(pushes.deliveriesTo(me)).singleElement().satisfies(delivery -> {
            assertThat(delivery.notification().title()).isEqualTo("문의에 답변이 왔어요");
            assertThat(delivery.notification().body()).isEqualTo("‘동기화가 멈춰요’");
            assertThat(delivery.notification().data()).isEqualTo(Map.of("type", "inquiry_answered", "inquiryId", id));
        });
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM push_deliveries WHERE user_id = ? AND notification_key = ?",
                        Long.class,
                        me,
                        "moderation:inquiry:" + id + ":answered"))
                .isEqualTo(1);

        ResponseEntity<String> again =
                post("/admin/v1/inquiries/" + id + "/answer", bearer(operator), "{\"answer\":\"다시 답합니다\"}");
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        awaitStaysFalse(Duration.ofMillis(300), () -> pushes.deliveriesTo(me).size() > 1);
    }

    /**
     * 정지된 계정에도 답변 알림은 한 번 간다(기획 2026-10-28) — 다른 알림은 가지 않지만, 정지 사유를 물은 사람이 답이 온 것을 알 길이 이것뿐이다.
     * 답은 문의함의 점으로도 보인다.
     */
    @Test
    void aSuspendedPersonGetsThePushOnceAndSeesTheUnreadAnswer() throws Exception {
        UUID me = user();
        String id = submit(me, "정지 사유가 궁금해요");
        suspend(me);

        answer(id);

        awaitUntil(Duration.ofSeconds(5), () -> !pushes.deliveriesTo(me).isEmpty());
        awaitStaysFalse(Duration.ofMillis(300), () -> pushes.deliveriesTo(me).size() > 1);
        assertThat(pushes.deliveriesTo(me)).singleElement().satisfies(delivery -> assertThat(
                        delivery.notification().data())
                .isEqualTo(Map.of("type", "inquiry_answered", "inquiryId", id)));
        assertThat(read(me, "/v1/inquiries/unread-count").get("count").asLong()).isEqualTo(1);
    }

    /** 정지 사유를 묻고 답을 보는 길이라 정지 중에도 열려 있다. 다른 길은 그대로 403이다. */
    @Test
    void aSuspendedPersonCanStillReadTheirInquiries() throws Exception {
        UUID me = user();
        String id = submit(me, "정지 사유가 궁금해요");
        answer(id);
        suspend(me);

        assertThat(get("/v1/teams", bearer(accessTokenFor(me))).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(read(me, "/v1/inquiries/unread-count").get("count").asLong()).isEqualTo(1);
        assertThat(ids(read(me, "/v1/inquiries"))).containsExactly(id);
        assertThat(read(me, "/v1/inquiries/" + id).get("answer").asText()).isEqualTo(ANSWER);
        assertThat(read(me, "/v1/inquiries/unread-count").get("count").asLong()).isZero();
    }

    /** 탈퇴한 계정은 다른 길과 같이 401이다. */
    @Test
    void aWithdrawnPersonCannotReadTheInbox() {
        UUID me = user();
        submit(me, "탈퇴 전 문의");
        jdbc.update("UPDATE users SET deleted_at = now() WHERE id = ?", me);

        assertThat(get("/v1/inquiries", bearer(accessTokenFor(me))).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get("/v1/inquiries/unread-count", bearer(accessTokenFor(me))).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private String submit(UUID userId, String title) {
        ResponseEntity<String> created = post(
                "/v1/inquiries",
                bearer(accessTokenFor(userId)),
                """
                {"category":"BUG","title":"%s","content":"본문입니다","contactEmail":"me@example.com"}
                """
                        .formatted(title));
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        try {
            return json.readTree(created.getBody()).get("id").asText();
        } catch (Exception unreadable) {
            throw new IllegalStateException(unreadable);
        }
    }

    private void answer(String inquiryId) {
        ResponseEntity<String> answered = post(
                "/admin/v1/inquiries/" + inquiryId + "/answer", bearer(operator), "{\"answer\":\"" + ANSWER + "\"}");
        assertThat(answered.getStatusCode()).as(answered.getBody()).isEqualTo(HttpStatus.OK);
    }

    /** 접수가 연 운영 건. 분류가 아직 열지 않았으면 시험이 연다. */
    private UUID caseOf(String inquiryId, UUID owner) {
        List<UUID> opened =
                jdbc.queryForList("SELECT id FROM support_cases WHERE inquiry_id = ?::uuid", UUID.class, inquiryId);
        if (!opened.isEmpty()) {
            return opened.getFirst();
        }
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO support_cases (id, kind, inquiry_id, owner_id, state, topic, created_at, updated_at)
                VALUES (?, 'INQUIRY', ?::uuid, ?, 'AWAITING', 'BUG', now(), now())
                """,
                id,
                inquiryId,
                owner);
        return id;
    }

    private void suspend(UUID userId) {
        jdbc.update(
                "UPDATE users SET suspended_at = ?, suspended_until = NULL, suspension_reason = '시험' WHERE id = ?",
                OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1),
                userId);
    }

    private JsonNode read(UUID userId, String path) throws Exception {
        ResponseEntity<String> response = get(path, bearer(accessTokenFor(userId)));
        assertThat(response.getStatusCode()).as(path + " " + response.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    private static List<String> ids(JsonNode page) {
        List<String> ids = new ArrayList<>();
        page.get("content").forEach(row -> ids.add(row.get("id").asText()));
        return ids;
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private String admin() {
        UUID id = UUID.randomUUID();
        String email = "operator-" + id + "@omnime.test";
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', 'OPERATOR', 'ACTIVE')",
                id,
                email);
        admins.add(id);
        return adminTokens
                .issue(new Admin(id, email, "x", AdminRole.OPERATOR, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }

    private UUID user() {
        UUID id = newUser();
        users.add(id);
        return id;
    }
}
