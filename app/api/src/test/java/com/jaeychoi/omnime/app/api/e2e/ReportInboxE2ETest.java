package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * <b>내 신고(문의·신고함).</b> 실제 HTTP · 실제 Postgres로 앱에서 신고하고 콘솔에서 처리한 뒤 신고한 사람이 그것을 읽는다.
 *
 * <p>가장 먼저 지키는 것은 <b>새지 않는 것</b>이다 — 남의 신고는 없는 신고와 같은 404, 처리한 신고에도 대상 id·책임자·모임·조치·운영자가
 * 없고, 조치함과 문제 없음은 때와 남긴 말 말고는 똑같이 보인다. 응답 모양은 <b>키 목록</b>으로 본다 — 칸이 하나 늘면 여기서 깨져야 한다.
 */
class ReportInboxE2ETest extends WithdrawE2ESupport {

    private static final List<String> SUMMARY_FIELDS =
            List.of("id", "targetType", "reason", "status", "createdAt", "answeredAt", "unread");
    private static final List<String> DETAIL_FIELDS =
            List.of("id", "targetType", "reason", "status", "createdAt", "answeredAt", "notes", "answer");

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> users = new ArrayList<>();
    private final List<String> teams = new ArrayList<>();
    private final List<UUID> admins = new ArrayList<>();

    @Autowired
    private AdminTokenIssuer adminTokens;

    private String operator;
    private UUID leader;
    private UUID bully;
    private UUID reporter;
    private String teamId;

    @BeforeEach
    void setUp() throws Exception {
        operator = admin();
        leader = user();
        bully = user();
        reporter = user();
        JsonNode created = createTeam(leader);
        teamId = created.at("/team/id").asText();
        join(bully, created);
        join(reporter, created);
    }

    @AfterEach
    void cleanUp() {
        teams.forEach(team -> TeamCleanup.delete(jdbc, "id = ?::uuid", team));
        users.forEach(this::purge);
        admins.forEach(id -> {
            jdbc.update("DELETE FROM admin_audit_logs WHERE admin_id = ?", id);
            jdbc.update("DELETE FROM admins WHERE id = ?", id);
        });
    }

    @Test
    void listsOnlyMyReportsNewestFirstInTheAgreedShape() throws Exception {
        String older = report(reporter, "USER", bully.toString());
        String newer = report(reporter, "TEAM", teamId);
        report(bully, "USER", leader.toString());

        JsonNode page = read(reporter, "/v1/reports");

        assertThat(fieldNames(page)).contains("content", "nextCursor", "hasNext");
        assertThat(ids(page)).containsExactly(newer, older);
        JsonNode row = page.get("content").get(0);
        assertThat(fieldNames(row)).containsExactlyInAnyOrderElementsOf(SUMMARY_FIELDS);
        assertThat(row.get("targetType").asText()).isEqualTo("TEAM");
        assertThat(row.get("reason").asText()).isEqualTo("HARASSMENT");
        assertThat(row.get("status").asText()).isEqualTo("RECEIVED");
        assertThat(Instant.parse(row.get("createdAt").asText())).isNotNull();
        assertThat(row.get("answeredAt").isNull()).isTrue();
        assertThat(row.get("unread").asBoolean()).isFalse();
        assertThat(page.toString()).doesNotContain(teamId).doesNotContain(bully.toString());

        JsonNode first = read(reporter, "/v1/reports?limit=1");
        assertThat(ids(first)).containsExactly(newer);
        assertThat(ids(read(
                        reporter,
                        "/v1/reports?limit=1&cursor=" + first.get("nextCursor").asText())))
                .containsExactly(older);
        assertThat(get("/v1/reports?limit=0", bearer(accessTokenFor(reporter))).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    /** 남의 신고와 없는 신고는 같은 404다 — 본문까지 같은 모양이다. 남이 열어 봐도 주인의 읽지 않음은 그대로다. */
    @Test
    void someoneElsesReportIsNotFoundLikeAMissingOne() throws Exception {
        String mine = report(reporter, "USER", bully.toString());
        resolve(mine, "NONE");

        ResponseEntity<String> peek = get("/v1/reports/" + mine, bearer(accessTokenFor(leader)));
        ResponseEntity<String> missing = get("/v1/reports/" + UUID.randomUUID(), bearer(accessTokenFor(leader)));

        assertThat(peek.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(fieldNames(json.readTree(peek.getBody())))
                .containsExactlyInAnyOrderElementsOf(fieldNames(json.readTree(missing.getBody())));
        assertThat(peek.getBody()).doesNotContain(bully.toString()).doesNotContain(reporter.toString());
        assertThat(ids(read(leader, "/v1/reports"))).doesNotContain(mine);
        assertThat(read(reporter, "/v1/reports/unread-count").get("count").asLong())
                .isEqualTo(1);
    }

    /**
     * 처리한 신고에는 대상 id·책임자·모임·조치·처리한 운영자가 없다. 조치함(정지)과 문제 없음은 때와 남긴 말 말고는 똑같다 — 처리 결과를 신고한
     * 사람에게 알리지 않는다.
     */
    @Test
    void aResolvedReportRevealsNeitherTheTargetNorTheOutcome() throws Exception {
        String actioned = report(reporter, "USER", bully.toString());
        String dismissed = report(reporter, "USER", leader.toString());
        resolve(actioned, "SUSPEND_USER");
        resolve(dismissed, "NONE");

        JsonNode one = read(reporter, "/v1/reports/" + actioned);
        JsonNode other = read(reporter, "/v1/reports/" + dismissed);

        for (JsonNode detail : List.of(one, other)) {
            assertThat(fieldNames(detail)).containsExactlyInAnyOrderElementsOf(DETAIL_FIELDS);
            assertThat(detail.get("status").asText()).isEqualTo("ANSWERED");
            assertThat(detail.hasNonNull("answeredAt")).isTrue();
            assertThat(detail.hasNonNull("answer")).isTrue();
            assertThat(detail.toString())
                    .doesNotContain(bully.toString())
                    .doesNotContain(leader.toString())
                    .doesNotContain(teamId)
                    .doesNotContain(admins.getFirst().toString())
                    .doesNotContain("ACTIONED")
                    .doesNotContain("DISMISSED")
                    .doesNotContain("SUSPEND_USER")
                    .doesNotContain("resolution")
                    .doesNotContain("targetId");
        }
        assertThat(withoutTimeAndMessage(one)).isEqualTo(withoutTimeAndMessage(other));
        assertThat(withoutTimeAndMessage(
                        read(reporter, "/v1/reports").get("content").get(0)))
                .isEqualTo(withoutTimeAndMessage(
                        read(reporter, "/v1/reports").get("content").get(1)));
    }

    /** 처리되면 읽지 않은 것이 하나 늘고, 상세를 열면 준다. */
    @Test
    void aResolutionIsUnreadUntilTheDetailIsOpened() throws Exception {
        String mine = report(reporter, "USER", bully.toString());
        assertThat(read(reporter, "/v1/reports/unread-count").get("count").asLong())
                .isZero();

        resolve(mine, "NONE");

        assertThat(read(reporter, "/v1/reports/unread-count").get("count").asLong())
                .isEqualTo(1);
        JsonNode row = read(reporter, "/v1/reports").get("content").get(0);
        assertThat(row.get("status").asText()).isEqualTo("ANSWERED");
        assertThat(row.get("unread").asBoolean()).isTrue();

        read(reporter, "/v1/reports/" + mine);

        assertThat(read(reporter, "/v1/reports/unread-count").get("count").asLong())
                .isZero();
        assertThat(read(reporter, "/v1/reports")
                        .get("content")
                        .get(0)
                        .get("unread")
                        .asBoolean())
                .isFalse();
    }

    /** 신고마다 다를 수밖에 없는 칸(id·때·남긴 말)을 뺀다 — 남은 것이 같으면 처리 결과가 보이지 않는다. */
    private static JsonNode withoutTimeAndMessage(JsonNode node) {
        ObjectNode copy = node.deepCopy();
        copy.remove(List.of("id", "createdAt", "answeredAt", "answer"));
        return copy;
    }

    private String report(UUID who, String type, String targetId) throws Exception {
        ResponseEntity<String> created = post(
                "/v1/reports",
                bearer(accessTokenFor(who)),
                "{\"targetType\": \"" + type + "\", \"targetId\": \"" + targetId + "\", \"reason\": \"HARASSMENT\"}");
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(created.getBody()).get("reportId").asText();
    }

    private void resolve(String reportId, String action) {
        ResponseEntity<String> resolved = post(
                "/admin/v1/reports/" + reportId + "/resolve", bearer(operator), "{\"action\": \"" + action + "\"}");
        assertThat(resolved.getStatusCode()).as(resolved.getBody()).isEqualTo(HttpStatus.OK);
    }

    private JsonNode read(UUID userId, String path) throws Exception {
        ResponseEntity<String> response = get(path, bearer(accessTokenFor(userId)));
        assertThat(response.getStatusCode()).as(path + " " + response.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    private JsonNode createTeam(UUID owner) throws Exception {
        JsonNode created = json.readTree(post(
                        "/v1/teams",
                        bearer(accessTokenFor(owner)),
                        "{\"name\": \"독서 모임\", \"color\": \"#FF8A00\", \"joinPolicy\": \"AUTO\"}")
                .getBody());
        teams.add(created.at("/team/id").asText());
        return created;
    }

    private void join(UUID userId, JsonNode created) {
        String url = created.at("/invite/url").asText();
        String token = url.substring(url.lastIndexOf('/') + 1);
        assertThat(post("/v1/team-invites/join", bearer(accessTokenFor(userId)), "{\"token\": \"" + token + "\"}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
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
