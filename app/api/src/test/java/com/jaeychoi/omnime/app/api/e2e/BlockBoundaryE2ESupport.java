package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 차단·정지·숨김의 경계 시험이 함께 쓰는 바탕. 실제 HTTP로 사람·모임·일정·조율·공유를 만들고, 만든 것은 끝나면 지운다.
 *
 * <p>사람은 늘 넷이다 — A가 B를 차단하고, C는 둘과 함께 있는 제3자, D는 아무 관계도 없는 사람이다. 시험이 보는 것은 대부분 "가려지지 말아야
 * 할 것이 가려지지 않았는가"다. 사진 주소가 실제로 실리도록 공개 사진 주소의 바탕만 정해 둔다(밖으로 나가는 호출은 없다).
 */
@TestPropertySource(properties = "storage.public-base-url=https://photos.omnime.test")
abstract class BlockBoundaryE2ESupport extends WithdrawE2ESupport {

    protected static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    protected final ObjectMapper json = new ObjectMapper();
    private final List<UUID> users = new ArrayList<>();
    private final List<String> teams = new ArrayList<>();
    private final Map<UUID, String> nicknames = new HashMap<>();
    private final List<UUID> admins = new ArrayList<>();
    private final Set<UUID> withPhotos = new HashSet<>();

    @Autowired
    private AdminTokenIssuer adminTokens;

    @Autowired
    protected RecordingPushGateway pushes;

    @BeforeEach
    void clearPushes() {
        pushes.clear();
    }

    @AfterEach
    void cleanUp() {
        // 모임 행을 지우면 근무표 시간대가 함께 사라진다 — 근무 곁 줄이 막으므로(RESTRICT) 먼저 지운다(앱의 완전 삭제 purgeTeam과 같다).
        teams.forEach(team -> jdbc.update(
                "DELETE FROM schedule_shifts f USING shift_types st JOIN rosters r ON r.id = st.roster_id"
                        + " WHERE st.id = f.shift_type_id AND r.team_id = ?::uuid",
                team));
        teams.forEach(team -> TeamCleanup.delete(jdbc, "id = ?::uuid", team));
        users.forEach(this::purge);
        admins.forEach(id -> {
            jdbc.update("DELETE FROM admin_audit_logs WHERE admin_id = ?", id);
            jdbc.update("DELETE FROM admins WHERE id = ?", id);
        });
    }

    /** 운영 콘솔의 운영자 토큰. */
    protected String operator() {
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

    protected ResponseEntity<String> asAdmin(String token, HttpMethod method, String path, String body) {
        HttpHeaders headers = bearer(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    /**
     * 이름이 정해진 사람. 닉네임은 서비스 전체에서 겹칠 수 없으므로 뒤에 짧은 꼬리를 붙인다 — 시험은 {@link #nicknameOf}로 실제 이름을 본다.
     */
    protected UUID person(String name) {
        UUID id = UUID.randomUUID();
        String nickname = name + "-" + id.toString().substring(0, 4);
        jdbc.update("INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)", id, nickname);
        users.add(id);
        nicknames.put(id, nickname);
        return id;
    }

    /** 사진이 있는 사람 — 이름과 함께 사진도 가려지는지·남는지를 본다. */
    protected UUID personWithPhoto(String nickname) {
        UUID id = person(nickname);
        UUID asset = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO assets (id, user_id, type, object_key, mime_type) VALUES (?, ?, 'PROFILE_PHOTO', ?, 'image/jpeg')",
                asset,
                id,
                "profile/" + asset + ".jpg");
        jdbc.update("UPDATE users SET profile_photo_asset_id = ? WHERE id = ?", asset, id);
        withPhotos.add(id);
        return id;
    }

    /** 탈퇴한 사람처럼 — 탈퇴는 모임에 있으면 막히므로 표시만 바로 남긴다. */
    protected void withdraw(UUID userId) {
        jdbc.update("UPDATE users SET deleted_at = now() WHERE id = ?", userId);
    }

    protected HttpHeaders as(UUID userId) {
        return bearer(accessTokenFor(userId));
    }

    protected JsonNode read(UUID viewer, String path) throws Exception {
        ResponseEntity<String> response = get(path, as(viewer));
        assertThat(response.getStatusCode()).as(path + " " + response.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    protected HttpStatus status(UUID viewer, String path) {
        return HttpStatus.valueOf(get(path, as(viewer)).getStatusCode().value());
    }

    protected ResponseEntity<String> send(UUID userId, HttpMethod method, String path, String body) {
        HttpHeaders headers = as(userId);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    protected String code(ResponseEntity<String> response) throws Exception {
        return json.readTree(response.getBody()).path("code").asText();
    }

    // ---- 모임

    /** 자동 승인 모임. 만든 응답(모임과 초대)을 돌려준다. */
    protected JsonNode team(UUID owner, String name) throws Exception {
        return team(owner, name, "AUTO");
    }

    protected JsonNode team(UUID owner, String name, String joinPolicy) throws Exception {
        ResponseEntity<String> created = post(
                "/v1/teams",
                as(owner),
                "{\"name\": \"" + name + "\", \"color\": \"#FF8A00\", \"joinPolicy\": \"" + joinPolicy + "\"}");
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        JsonNode body = json.readTree(created.getBody());
        teams.add(body.at("/team/id").asText());
        return body;
    }

    protected static String idOf(JsonNode team) {
        return team.at("/team/id").asText();
    }

    protected static String inviteToken(JsonNode team) {
        String url = team.at("/invite/url").asText();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    protected ResponseEntity<String> join(UUID userId, JsonNode team) {
        return post("/v1/team-invites/join", as(userId), "{\"token\": \"" + inviteToken(team) + "\"}");
    }

    protected void joined(UUID userId, JsonNode team) {
        ResponseEntity<String> response = join(userId, team);
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.OK);
    }

    protected ResponseEntity<String> resolveInvite(UUID userId, JsonNode team) {
        return post("/v1/team-invites/resolve", as(userId), "{\"token\": \"" + inviteToken(team) + "\"}");
    }

    // ---- 모임 일정

    /** 이틀 뒤 오전 10시(UTC) 시작, 모임 전체 대상. */
    protected String teamSchedule(UUID creator, String team, String title) throws Exception {
        return teamSchedule(creator, team, title, inDays(2), "");
    }

    /**
     * @param extra 본문 끝에 덧붙일 칸들 — {@code , "audience": "SELECTED", ...}처럼 쉼표로 시작한다
     */
    protected String teamSchedule(UUID creator, String team, String title, OffsetDateTime start, String extra)
            throws Exception {
        ResponseEntity<String> created = post(
                "/v1/teams/" + team + "/schedules",
                as(creator),
                "{\"title\": \"" + title + "\", \"startAt\": \"" + start + "\", \"endAt\": \"" + start.plusHours(2)
                        + "\", \"timezone\": \"Asia/Seoul\", \"categoryType\": \"PLAIN\"" + extra + "}");
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(created.getBody()).get("id").asText();
    }

    protected void answer(UUID userId, String scheduleId, String answer) {
        ResponseEntity<String> answered = send(
                userId,
                HttpMethod.PUT,
                "/v1/schedules/" + scheduleId + "/team/answer",
                "{\"answer\": \"" + answer + "\"}");
        assertThat(answered.getStatusCode()).as(answered.getBody()).isEqualTo(HttpStatus.OK);
    }

    protected void attend(UUID userId, String scheduleId) {
        answer(userId, scheduleId, "JOIN");
    }

    protected void apply(UUID userId, String scheduleId) {
        ResponseEntity<String> applied = post("/v1/schedules/" + scheduleId + "/team/apply", as(userId), "{}");
        assertThat(applied.getStatusCode()).as(applied.getBody()).isEqualTo(HttpStatus.OK);
    }

    /** 일정을 지금으로부터 옮긴다 — 지난 일정·진행 중 일정은 API로 만들 수 없어서 시작·끝만 고쳐 쓴다. */
    protected void moveSchedule(String scheduleId, OffsetDateTime start, OffsetDateTime end) {
        jdbc.update(
                "UPDATE schedules SET start_at = ?, end_at = ? WHERE id = ?::uuid",
                start.withOffsetSameInstant(ZoneOffset.UTC),
                end.withOffsetSameInstant(ZoneOffset.UTC),
                scheduleId);
    }

    protected List<String> teamScheduleIds(UUID viewer, String team, String scope) throws Exception {
        JsonNode page = read(viewer, "/v1/teams/" + team + "/schedules?limit=50&scope=" + scope);
        List<String> ids = new ArrayList<>();
        page.get("content").forEach(row -> ids.add(row.get("id").asText()));
        return ids;
    }

    protected JsonNode teamScheduleRow(UUID viewer, String team, String scheduleId) throws Exception {
        for (String scope : List.of("UPCOMING", "PAST")) {
            JsonNode page = read(viewer, "/v1/teams/" + team + "/schedules?limit=50&scope=" + scope);
            for (JsonNode row : page.get("content")) {
                if (row.get("id").asText().equals(scheduleId)) {
                    return row;
                }
            }
        }
        throw new AssertionError("no row " + scheduleId + " for " + viewer);
    }

    // ---- 일정 조율

    /** 열흘 뒤 하루, 18~22시 칸에서 한 시간. 만든 사람은 18시부터 한 시간을 고른다. */
    protected JsonNode poll(UUID creator, String team, String title) throws Exception {
        return poll(creator, team, title, "");
    }

    protected JsonNode poll(UUID creator, String team, String title, String extra) throws Exception {
        LocalDate day = pollDay();
        ResponseEntity<String> created = post(
                "/v1/teams/" + team + "/time-polls",
                as(creator),
                """
                {"title": "%s", "categoryType": "PLAIN", "unit": "TIME", "dateMode": "DATES",
                 "dates": ["%s"], "windowStart": "18:00", "windowEnd": "22:00", "durationMinutes": 60,
                 "timezone": "Asia/Seoul", "myAnswer": {"slotStarts": ["%sT18:00:00+09:00", "%sT18:30:00+09:00"]}%s}
                """
                        .formatted(title, day, day, day, extra));
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(created.getBody());
    }

    /** 그 시각부터 한 시간 — 30분 칸 둘을 고른다. */
    protected ResponseEntity<String> answerPoll(UUID userId, String pollId, String hour) {
        String start = pollDay() + "T" + hour + ":00+09:00";
        String half = pollDay() + "T" + hour.substring(0, 2) + ":30:00+09:00";
        return send(
                userId,
                HttpMethod.PUT,
                "/v1/time-polls/" + pollId + "/answer",
                "{\"slotStarts\": [\"" + start + "\", \"" + half + "\"]}");
    }

    protected static LocalDate pollDay() {
        return LocalDate.now(SEOUL).plusDays(10);
    }

    // ---- 공유 일정

    /** 내 일정 하나(이틀 뒤). */
    protected String personalSchedule(UUID owner, String title) throws Exception {
        return personalSchedule(owner, title, inDays(2), "");
    }

    protected String personalSchedule(UUID owner, String title, OffsetDateTime start, String extra) throws Exception {
        ResponseEntity<String> created = post(
                "/v1/schedules",
                as(owner),
                "{\"title\": \"" + title + "\", \"startAt\": \"" + start + "\", \"endAt\": \"" + start.plusHours(1)
                        + "\", \"allDay\": false, \"timezone\": \"Asia/Seoul\"" + extra + "}");
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(created.getBody()).get("id").asText();
    }

    /** 함께하기 링크의 토큰. */
    protected String shareLink(UUID owner, String scheduleId) throws Exception {
        ResponseEntity<String> created =
                post("/v1/schedules/" + scheduleId + "/share-links", as(owner), "{\"role\": \"EDITOR\"}");
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        String url = json.readTree(created.getBody()).get("url").asText();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    protected ResponseEntity<String> acceptLink(UUID userId, String token) {
        return post("/v1/share-links/accept", as(userId), "{\"token\": \"" + token + "\"}");
    }

    protected ResponseEntity<String> resolveLink(UUID userId, String token) {
        return post("/v1/share-links/resolve", as(userId), "{\"token\": \"" + token + "\"}");
    }

    // ---- 차단

    protected void block(UUID me, UUID them) {
        block(me, them, "");
    }

    /** @param choices 본문 끝에 덧붙일 고른 것들 — {@code , "cancelAttendanceEventIds": [...]} */
    protected void block(UUID me, UUID them, String choices) {
        ResponseEntity<String> blocked = post("/v1/me/blocks", as(me), "{\"userId\": \"" + them + "\"" + choices + "}");
        assertThat(blocked.getStatusCode()).as(blocked.getBody()).isEqualTo(HttpStatus.CREATED);
    }

    protected void unblock(UUID me, UUID them) {
        assertThat(delete("/v1/me/blocks/" + them, as(me)).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    // ---- 시각

    protected static OffsetDateTime inDays(int days) {
        return OffsetDateTime.now(ZoneOffset.UTC)
                .plusDays(days)
                .withHour(1)
                .withMinute(0)
                .withSecond(0)
                .withNano(0);
    }

    // ---- 사람 줄 훑기

    /** 응답 안의 {@code userId}를 가진 줄 전부 — 어디에 있든. */
    protected static List<JsonNode> personRows(JsonNode node) {
        List<JsonNode> rows = new ArrayList<>();
        collect(node, rows);
        return rows;
    }

    private static void collect(JsonNode node, List<JsonNode> rows) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            if (node.has("userId")) {
                rows.add(node);
            }
            node.elements().forEachRemaining(child -> collect(child, rows));
        } else if (node.isArray()) {
            node.forEach(child -> collect(child, rows));
        }
    }

    /** 응답 안에서 {@code userId}가 이 사람인 줄 전부. */
    protected static List<JsonNode> rowsOf(JsonNode node, UUID userId) {
        return personRows(node).stream()
                .filter(row -> row.get("userId").asText().equals(userId.toString()))
                .toList();
    }

    // ---- 사람 줄 판정

    /** 보는 사람에게 이 사람이 어떻게 보여야 하나. */
    protected enum Seen {
        /** 이름·사진이 그대로, 차단 표시 없음. */
        PLAIN,
        /** 내가 차단한 사람 — 줄은 남고 {@code blocked: true}, 이름·사진 없음. */
        BLOCKED_BY_ME,
        /** 나를 차단한 사람·탈퇴한 사람 — 줄은 남고 이름·사진만 없음, 차단 표시 없음. */
        NAMELESS
    }

    /**
     * 응답 안의 사람 줄({@code userId})과 만든 사람 칸({@code creatorId}/{@code creatorName}/{@code creatorBlocked})이 모두 기대대로인가.
     * 이름이 있어야 하는 줄은 <b>그 사람의 실제 이름</b>이어야 하고 사진 주소도 있어야 한다.
     *
     * @param special 평범하지 않게 보여야 할 사람. 없는 사람은 모두 {@link Seen#PLAIN}
     */
    protected void assertPeople(String label, JsonNode view, Map<UUID, Seen> special) {
        for (JsonNode row : personRows(view)) {
            UUID userId = UUID.fromString(row.get("userId").asText());
            Seen seen = special.getOrDefault(userId, Seen.PLAIN);
            String where = label + " row " + nicknames.get(userId) + " " + row;
            if (row.has("blocked")) {
                assertThat(row.get("blocked").asBoolean()).as(where).isEqualTo(seen == Seen.BLOCKED_BY_ME);
            }
            if (row.has("name")) {
                if (seen == Seen.PLAIN) {
                    assertThat(row.get("name").asText(null)).as(where).isEqualTo(nicknames.get(userId));
                } else {
                    assertThat(row.get("name").isNull()).as(where).isTrue();
                }
            }
            if (row.has("photoUrl")) {
                assertThat(row.get("photoUrl").isNull())
                        .as(where)
                        .isEqualTo(seen != Seen.PLAIN || !withPhotos.contains(userId));
            }
        }
        for (JsonNode row : creatorRows(view)) {
            UUID creator = UUID.fromString(row.get("creatorId").asText());
            Seen seen = special.getOrDefault(creator, Seen.PLAIN);
            String where = label + " creator " + nicknames.get(creator) + " " + row.get("creatorName");
            if (row.has("creatorBlocked")) {
                assertThat(row.get("creatorBlocked").asBoolean()).as(where).isEqualTo(seen == Seen.BLOCKED_BY_ME);
            }
            if (seen == Seen.PLAIN) {
                assertThat(row.get("creatorName").asText(null)).as(where).isEqualTo(nicknames.get(creator));
            } else {
                assertThat(row.get("creatorName").isNull()).as(where).isTrue();
            }
        }
    }

    protected void assertAllPlain(String label, JsonNode view) {
        assertPeople(label, view, Map.of());
    }

    protected static Map<UUID, Seen> seen(UUID userId, Seen how) {
        return Map.of(userId, how);
    }

    private static List<JsonNode> creatorRows(JsonNode node) {
        List<JsonNode> rows = new ArrayList<>();
        collectCreators(node, rows);
        return rows;
    }

    private static void collectCreators(JsonNode node, List<JsonNode> rows) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            if (node.has("creatorId")
                    && node.has("creatorName")
                    && !node.get("creatorId").isNull()) {
                rows.add(node);
            }
            node.elements().forEachRemaining(child -> collectCreators(child, rows));
        } else if (node.isArray()) {
            node.forEach(child -> collectCreators(child, rows));
        }
    }

    protected String nicknameOf(UUID userId) {
        return nicknames.get(userId);
    }

    protected static Set<UUID> setOf(UUID... ids) {
        return Set.of(ids);
    }
}
