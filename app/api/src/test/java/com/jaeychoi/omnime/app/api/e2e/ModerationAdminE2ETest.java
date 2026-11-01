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
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * <b>신고가 처리되기까지.</b> 실제 HTTP · 실제 Postgres로 앱에서 신고하고 콘솔에서 연다 — 가린 목록, 원문 보기의 기록, 정지(앱 요청이 403
 * ACCOUNT_SUSPENDED가 되고 쓴 글은 남는다), 모임 숨김(멤버에게도 사라지고 모임장에게 알림 한 번), 신고한 사람에게 "신고를 처리했어요" 한 번,
 * 두 번 처리하지 않기, 운영 기록(OWNER만).
 */
class ModerationAdminE2ETest extends WithdrawE2ESupport {

    private static final OffsetDateTime LATER = OffsetDateTime.now(ZoneOffset.UTC)
            .plusDays(3)
            .withHour(10)
            .withMinute(0)
            .withSecond(0)
            .withNano(0);

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> users = new ArrayList<>();
    private final List<String> teams = new ArrayList<>();
    private final List<UUID> admins = new ArrayList<>();

    @Autowired
    private AdminTokenIssuer adminTokens;

    @Autowired
    private RecordingPushGateway pushes;

    private String operator;
    private String viewer;
    private String owner;

    @BeforeEach
    void setUp() {
        operator = admin(AdminRole.OPERATOR);
        viewer = admin(AdminRole.VIEWER);
        owner = admin(AdminRole.OWNER);
        pushes.clear();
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
    void suspendingFromAReportLocksTheAccountAndTellsTheReporterOnce() throws Exception {
        UUID leader = user();
        UUID bully = user();
        UUID reporter = user();
        JsonNode created = createTeam(leader, "독서 모임");
        join(bully, created);
        join(reporter, created);
        String reportId = json.readTree(post(
                                "/v1/reports",
                                bearer(accessTokenFor(reporter)),
                                "{\"targetType\": \"USER\", \"targetId\": \"" + bully
                                        + "\", \"reason\": \"HARASSMENT\"}")
                        .getBody())
                .get("reportId")
                .asText();

        JsonNode inbox = json.readTree(
                adminGet("/admin/v1/reports?status=PENDING", viewer).getBody());
        assertThat(inbox.get("pendingCount").asLong()).isPositive();
        JsonNode row = rowOf(inbox.get("content"), reportId);
        assertThat(row.get("maskedTarget").asText()).matches("●+");
        assertThat(adminGet("/admin/v1/reports/" + reportId + "/original", viewer)
                        .getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        JsonNode original = json.readTree(adminGet("/admin/v1/reports/" + reportId + "/original", operator)
                .getBody());
        assertThat(original.at("/fields/nickname").asText()).startsWith("e2e-");
        assertThat(original.get("targetDeleted").asBoolean()).isFalse();

        ResponseEntity<String> resolved =
                adminPost("/admin/v1/reports/" + reportId + "/resolve", operator, "{\"action\": \"SUSPEND_USER\"}");

        assertThat(resolved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(resolved.getBody()).at("/report/status").asText())
                .isEqualTo("ACTIONED");
        ResponseEntity<String> locked = get("/v1/teams", bearer(accessTokenFor(bully)));
        assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(json.readTree(locked.getBody()).get("code").asText()).isEqualTo("ACCOUNT_SUSPENDED");
        assertThat(json.readTree(locked.getBody())
                        .at("/details/0/suspendedUntil")
                        .isNull())
                .isTrue();
        awaitUntil(Duration.ofSeconds(5), () -> !pushes.deliveriesTo(reporter).isEmpty());
        assertThat(pushes.deliveriesTo(reporter)).singleElement().satisfies(delivery -> {
            assertThat(delivery.notification().body()).isEqualTo("신고를 처리했어요.");
            assertThat(delivery.notification().data())
                    .isEqualTo(Map.of("type", "report_resolved", "reportId", reportId));
        });

        ResponseEntity<String> again =
                adminPost("/admin/v1/reports/" + reportId + "/resolve", operator, "{\"action\": \"NONE\"}");
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        awaitStaysFalse(
                Duration.ofMillis(300), () -> pushes.deliveriesTo(reporter).size() > 1);

        JsonNode detail =
                json.readTree(adminGet("/admin/v1/users/" + bully, operator).getBody());
        assertThat(detail.at("/suspension/active").asBoolean()).isTrue();
        assertThat(detail.at("/moderation/reportsReceived").asLong()).isEqualTo(1);
        assertThat(adminDelete("/admin/v1/users/" + bully + "/suspension", operator)
                        .getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(get("/v1/teams", bearer(accessTokenFor(bully))).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        JsonNode audit = json.readTree(
                adminGet("/admin/v1/audit-logs?targetId=" + bully, owner).getBody());
        assertThat(audit.get("content").findValuesAsText("action")).contains("SUSPEND_USER", "UNSUSPEND_USER");
        assertThat(adminGet("/admin/v1/audit-logs", operator).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    /** 신고된 모임 일정을 주인이 지워도 운영자의 원문 보기에는 증거로 남고, 지웠다고 알린다. 앱에서는 사라진다. */
    @Test
    void aReportedScheduleDeletedByItsOwnerStaysVisibleAsEvidence() throws Exception {
        UUID leader = user();
        UUID member = user();
        JsonNode created = createTeam(leader, "증거 모임");
        String team = created.at("/team/id").asText();
        join(member, created);
        String schedule = json.readTree(post(
                                "/v1/teams/" + team + "/schedules",
                                bearer(accessTokenFor(leader)),
                                "{\"title\": \"지울 연습\", \"startAt\": \"" + LATER + "\", \"endAt\": \""
                                        + LATER.plusHours(1) + "\", \"timezone\": \"Asia/Seoul\","
                                        + " \"categoryType\": \"PLAIN\"}")
                        .getBody())
                .get("id")
                .asText();
        String reportId = json.readTree(post(
                                "/v1/reports",
                                bearer(accessTokenFor(member)),
                                "{\"targetType\": \"TEAM_SCHEDULE\", \"targetId\": \"" + schedule
                                        + "\", \"reason\": \"SPAM\"}")
                        .getBody())
                .get("reportId")
                .asText();

        assertThat(http.exchange(
                                "/v1/schedules/" + schedule,
                                HttpMethod.DELETE,
                                new HttpEntity<>(bearer(accessTokenFor(leader))),
                                String.class)
                        .getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);

        JsonNode original = json.readTree(adminGet("/admin/v1/reports/" + reportId + "/original", operator)
                .getBody());
        assertThat(original.at("/fields/title").asText()).isEqualTo("지울 연습");
        assertThat(original.get("targetDeleted").asBoolean()).isTrue();
        assertThat(get("/v1/schedules/" + schedule, bearer(accessTokenFor(member)))
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void hidingATeamFromAScheduleReportHidesItForMembersAndTellsTheOwnerOnce() throws Exception {
        UUID leader = user();
        UUID member = user();
        JsonNode created = createTeam(leader, "축구 모임");
        String team = created.at("/team/id").asText();
        join(member, created);
        String schedule = json.readTree(post(
                                "/v1/teams/" + team + "/schedules",
                                bearer(accessTokenFor(leader)),
                                "{\"title\": \"연습\", \"startAt\": \"" + LATER + "\", \"endAt\": \"" + LATER.plusHours(1)
                                        + "\", \"timezone\": \"Asia/Seoul\","
                                        + " \"categoryType\": \"PLAIN\"}")
                        .getBody())
                .get("id")
                .asText();
        String reportId = json.readTree(post(
                                "/v1/reports",
                                bearer(accessTokenFor(member)),
                                "{\"targetType\": \"TEAM_SCHEDULE\", \"targetId\": \"" + schedule
                                        + "\", \"reason\": \"SPAM\"}")
                        .getBody())
                .get("reportId")
                .asText();

        assertThat(adminPost("/admin/v1/reports/" + reportId + "/resolve", operator, "{\"action\": \"HIDE_TEAM\"}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(adminPut("/admin/v1/teams/" + team + "/hidden", operator).getStatusCode())
                .as("이미 숨긴 모임을 다시 숨겨도 아무 일도 없다")
                .isEqualTo(HttpStatus.OK);

        assertThat(get("/v1/teams/" + team, bearer(accessTokenFor(member))).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get("/v1/teams/" + team, bearer(accessTokenFor(leader))).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get("/v1/schedules/" + schedule, bearer(accessTokenFor(member)))
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        awaitUntil(Duration.ofSeconds(5), () -> !hiddenNotices(leader).isEmpty());
        awaitStaysFalse(Duration.ofMillis(300), () -> hiddenNotices(leader).size() > 1);
        assertThat(hiddenNotices(member)).as("멤버에게는 알리지 않는다").isEmpty();
        JsonNode adminDetail =
                json.readTree(adminGet("/admin/v1/teams/" + team, viewer).getBody());
        assertThat(adminDetail.get("hiddenAt").isNull()).isFalse();
        assertThat(adminDetail.get("maskedName").asText()).matches("●+");

        assertThat(adminDelete("/admin/v1/teams/" + team + "/hidden", operator).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(get("/v1/teams/" + team, bearer(accessTokenFor(member))).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(get("/v1/schedules/" + schedule, bearer(accessTokenFor(member)))
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(jdbc.queryForList(
                        "SELECT action FROM admin_audit_logs WHERE target_id = ?::uuid ORDER BY created_at",
                        String.class,
                        team))
                .containsExactly("HIDE_TEAM", "UNHIDE_TEAM");
    }

    private List<RecordingPushGateway.Delivery> hiddenNotices(UUID userId) {
        return pushes.deliveriesTo(userId).stream()
                .filter(delivery -> delivery.notification().body().equals("운영 정책에 따라 모임이 가려졌어요."))
                .toList();
    }

    private JsonNode createTeam(UUID leader, String name) throws Exception {
        JsonNode created = json.readTree(post(
                        "/v1/teams",
                        bearer(accessTokenFor(leader)),
                        "{\"name\": \"" + name + "\", \"color\": \"#FF8A00\", \"joinPolicy\": \"AUTO\"}")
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

    private static JsonNode rowOf(JsonNode rows, String reportId) {
        for (JsonNode row : rows) {
            if (row.get("id").asText().equals(reportId)) {
                return row;
            }
        }
        throw new AssertionError("no row " + reportId);
    }

    private ResponseEntity<String> adminGet(String path, String token) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(token)), String.class);
    }

    private ResponseEntity<String> adminDelete(String path, String token) {
        return http.exchange(path, HttpMethod.DELETE, new HttpEntity<>(bearer(token)), String.class);
    }

    private ResponseEntity<String> adminPut(String path, String token) {
        return http.exchange(path, HttpMethod.PUT, new HttpEntity<>(bearer(token)), String.class);
    }

    private ResponseEntity<String> adminPost(String path, String token, String body) {
        HttpHeaders headers = bearer(token);
        return post(path, headers, body);
    }

    private String admin(AdminRole role) {
        UUID id = UUID.randomUUID();
        String email = role.name().toLowerCase() + "-" + id + "@omnime.test";
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, 'ACTIVE')",
                id,
                email,
                role.name());
        admins.add(id);
        return adminTokens
                .issue(new Admin(id, email, "x", role, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }

    private UUID user() {
        UUID id = newUser();
        users.add(id);
        return id;
    }
}
