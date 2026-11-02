package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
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
import com.jaeychoi.omnime.domain.admin.marketing.DeliverMarketingPushes;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * 광고성 푸시 API를 실제 서버·실제 Postgres로 본다. 어드민 화면이 이 칸 이름에 맞춰 만들어지므로 이름이 바뀌면 여기서
 * 깨져야 한다.
 *
 * <p>워커는 이 프로파일에서 꺼져 있다. 발송은 {@link DeliverMarketingPushes}를 직접 한 번 돌려 본다 — 워커가 하는 일이
 * 그것뿐이고, 주기를 기다리면 시험이 시각에 매인다. 발송은 {@link RecordingPushGateway}가 막아 APNs로 나가지 않는다.
 *
 * <p>같은 데이터베이스를 다른 E2E와 나눠 쓰므로 받는 사람 수는 절대값이 아니라 이 시험이 심은 사람만큼의 차이로 본다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
@Import(MarketingPushE2EConfig.class)
class AdminMarketingPushE2ETest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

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
    private MarketingPushE2EConfig.SettableClock clock;

    @Autowired
    private RecordingPushGateway pushes;

    @Autowired
    private DeliverMarketingPushes deliverMarketingPushes;

    @Autowired
    private TokenIssuer userTokens;

    private final ObjectMapper json = new ObjectMapper();

    private final List<UUID> users = new ArrayList<>();

    @BeforeEach
    void setUp() {
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
        users.clear();
        pushes.clear();
        clock.set(seoulTomorrowAt(12, 0));
    }

    @Test
    @DisplayName("VIEWER는 받는 사람 수와 보낸 기록을 계약의 칸 이름 그대로 받는다")
    void viewerReadsAudienceAndHistoryWithContractFields() throws Exception {
        String viewer = token(AdminRole.VIEWER, AdminStatus.ACTIVE);

        JsonNode audience = body(get("/admin/v1/marketing-pushes/audience", viewer));
        assertThat(fields(audience))
                .containsExactlyInAnyOrder(
                        "recipients", "testRecipients", "quietHours", "sendableNow", "titleMaxLength", "bodyMaxLength");
        assertThat(audience.get("quietHours").get("start").asText()).isEqualTo("21:00");
        assertThat(audience.get("quietHours").get("end").asText()).isEqualTo("08:00");
        assertThat(audience.get("quietHours").get("zone").asText()).isEqualTo("Asia/Seoul");
        assertThat(audience.get("sendableNow").asBoolean()).isTrue();
        assertThat(audience.get("titleMaxLength").asInt()).isEqualTo(40);
        assertThat(audience.get("bodyMaxLength").asInt()).isEqualTo(120);

        JsonNode page = body(get("/admin/v1/marketing-pushes?size=5", viewer));
        assertThat(fields(page)).contains("content", "nextCursor", "hasNext", "totalElements");
    }

    @Test
    @DisplayName("VIEWER의 보내기는 403, 정지된 관리자는 읽기도 403이다")
    void viewerCannotSendAndSuspendedAdminCannotRead() {
        consentingUser(false);
        String viewer = token(AdminRole.VIEWER, AdminStatus.ACTIVE);

        assertThat(post(viewer, request("제목", "본문", false, 1)).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        String suspended = token(AdminRole.OWNER, AdminStatus.SUSPENDED);
        assertThat(get("/admin/v1/marketing-pushes/audience", suspended).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get("/admin/v1/marketing-pushes", suspended).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post(suspended, request("제목", "본문", false, 1)).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("OPERATOR가 보내면 동의한 사람에게만 규정 문구로 나가고 기록과 감사 로그가 남는다")
    void operatorSendsToConsentingUsersOnly() throws Exception {
        String operator = token(AdminRole.OPERATOR, AdminStatus.ACTIVE);
        long before = recipients(operator);
        UUID consenting = consentingUser(false);
        UUID nonConsenting = nonConsentingUser(false);
        UUID testAccount = consentingUser(true);
        long now = recipients(operator);
        assertThat(now - before).isEqualTo(1);

        ResponseEntity<String> accepted = post(operator, request("새 테마", "골라 보세요", false, now));

        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        JsonNode campaign = json.readTree(accepted.getBody());
        assertThat(fields(campaign)).containsExactlyInAnyOrder("id", "status");
        assertThat(campaign.get("status").asText()).isEqualTo("SENDING");
        drain();

        assertThat(pushes.deliveriesTo(consenting)).singleElement().satisfies(delivery -> {
            assertThat(delivery.notification().title()).isEqualTo("(광고) 새 테마");
            assertThat(delivery.notification().body()).isEqualTo("골라 보세요\n수신거부: 설정 › 알림");
            assertThat(delivery.notification().data())
                    .isEqualTo(Map.of(
                            "type",
                            "marketing",
                            "campaignId",
                            campaign.get("id").asText()));
        });
        assertThat(pushes.deliveriesTo(nonConsenting)).isEmpty();
        assertThat(pushes.deliveriesTo(testAccount)).isEmpty();

        JsonNode row = rowOf(operator, campaign.get("id").asText());
        assertThat(fields(row))
                .containsExactlyInAnyOrder(
                        "id",
                        "title",
                        "body",
                        "finalTitle",
                        "finalBody",
                        "test",
                        "requestedByEmail",
                        "createdAt",
                        "status",
                        "targeted",
                        "delivered",
                        "failed",
                        "skipped",
                        "opened",
                        "filter");
        assertThat(fields(row.get("filter")))
                .containsExactlyInAnyOrder("appVersionMin", "appVersionMax", "activeWithinDays", "inactiveForDays");
        assertThat(row.get("filter").get("appVersionMin").isNull()).isTrue();
        assertThat(row.get("opened").asLong()).isZero();
        assertThat(row.get("title").asText()).isEqualTo("새 테마");
        assertThat(row.get("finalTitle").asText()).isEqualTo("(광고) 새 테마");
        assertThat(row.get("requestedByEmail").asText()).contains("****@omnime.test");
        assertThat(row.get("status").asText()).isEqualTo("DONE");
        assertThat(row.get("targeted").asLong()).isEqualTo(now);
        assertThat(row.get("delivered").asLong()).isGreaterThanOrEqualTo(1);

        assertThat(jdbc.queryForObject(
                        "SELECT detail FROM admin_audit_logs WHERE action = 'SEND_MARKETING_PUSH' AND target_id = ?",
                        String.class,
                        UUID.fromString(campaign.get("id").asText())))
                .isEqualTo("test=false targeted=" + now);
    }

    @Test
    @DisplayName("시험 발송은 동의한 시험 계정에게만 간다 — 동의하지 않은 시험 계정과 일반 사용자는 받지 않는다")
    void testSendReachesOnlyConsentingTestAccounts() throws Exception {
        String operator = token(AdminRole.OPERATOR, AdminStatus.ACTIVE);
        UUID consentingTest = consentingUser(true);
        UUID nonConsentingTest = nonConsentingUser(true);
        UUID realUser = consentingUser(false);
        long testRecipients = body(get("/admin/v1/marketing-pushes/audience", operator))
                .get("testRecipients")
                .asLong();

        ResponseEntity<String> accepted = post(operator, request("시험", "본문", true, testRecipients));

        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        drain();
        assertThat(pushes.deliveriesTo(consentingTest)).hasSize(1);
        assertThat(pushes.deliveriesTo(nonConsentingTest)).isEmpty();
        assertThat(pushes.deliveriesTo(realUser)).isEmpty();
    }

    @Test
    @DisplayName("같은 열쇠로 다시 보내면 같은 캠페인이고 두 번 나가지 않는다")
    void resendingWithTheSameKeySendsOnce() throws Exception {
        String operator = token(AdminRole.OPERATOR, AdminStatus.ACTIVE);
        UUID consenting = consentingUser(false);
        Map<String, Object> request = request("한 번만", "본문", false, recipients(operator));

        String first =
                json.readTree(post(operator, request).getBody()).get("id").asText();
        String second =
                json.readTree(post(operator, request).getBody()).get("id").asText();
        drain();

        assertThat(second).isEqualTo(first);
        assertThat(pushes.deliveriesTo(consenting)).hasSize(1);
    }

    @Test
    @DisplayName("서울이 야간이면 409 QUIET_HOURS, 수가 바뀌었으면 409 AUDIENCE_CHANGED와 지금 수, 문구가 길면 400 코드다")
    void rejectsQuietHoursStaleCountAndLongCopyWithCodes() throws Exception {
        String operator = token(AdminRole.OPERATOR, AdminStatus.ACTIVE);
        consentingUser(false);
        long current = recipients(operator);

        ResponseEntity<String> stale = post(operator, request("제목", "본문", false, current + 1));
        assertThat(stale.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        JsonNode staleBody = json.readTree(stale.getBody());
        assertThat(staleBody.get("code").asText()).isEqualTo("AUDIENCE_CHANGED");
        assertThat(staleBody.get("details").get(0).get("recipients").asLong()).isEqualTo(current);

        ResponseEntity<String> tooLong = post(operator, request("가".repeat(41), "본문", false, current));
        assertThat(tooLong.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(json.readTree(tooLong.getBody()).get("code").asText()).isEqualTo("TITLE_TOO_LONG");

        clock.set(seoulTomorrowAt(22, 0));
        assertThat(body(get("/admin/v1/marketing-pushes/audience", operator))
                        .get("sendableNow")
                        .asBoolean())
                .isFalse();
        ResponseEntity<String> night = post(operator, request("제목", "본문", false, current));
        assertThat(night.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(night.getBody()).get("code").asText()).isEqualTo("QUIET_HOURS");
        ResponseEntity<String> nightTest = post(operator, request("제목", "본문", true, 0));
        assertThat(json.readTree(nightTest.getBody()).get("code").asText()).isEqualTo("QUIET_HOURS");
    }

    @Test
    @DisplayName("앱 버전·마지막 사용일로 좁힌 수를 보여 주고, 같은 조건으로 그 사람에게만 보내고 조건을 기록에 남긴다")
    void narrowsTheAudienceByAppVersionAndLastUse() throws Exception {
        String operator = token(AdminRole.OPERATOR, AdminStatus.ACTIVE);
        String query = "?appVersionMin=1.12&activeWithinDays=7";
        long before = recipients(operator, query);
        UUID matching = consentingUser(false);
        usedApp(matching, "1.12.0", 0);
        UUID oldApp = consentingUser(false);
        usedApp(oldApp, "1.11.9", 0);
        UUID longGone = consentingUser(false);
        usedApp(longGone, "1.12.0", 30);
        UUID unknown = consentingUser(false);
        long now = recipients(operator, query);
        assertThat(now - before).isEqualTo(1);

        Map<String, Object> request = new HashMap<>(request("새 기능", "확인해 보세요", false, now));
        request.put("appVersionMin", "1.12");
        request.put("activeWithinDays", 7);
        ResponseEntity<String> accepted = post(operator, request);
        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        String campaignId = json.readTree(accepted.getBody()).get("id").asText();
        drain();

        assertThat(pushes.deliveriesTo(matching)).hasSize(1);
        assertThat(pushes.deliveriesTo(oldApp)).isEmpty();
        assertThat(pushes.deliveriesTo(longGone)).isEmpty();
        assertThat(pushes.deliveriesTo(unknown)).isEmpty();
        JsonNode filter = rowOf(operator, campaignId).get("filter");
        assertThat(filter.get("appVersionMin").asText()).isEqualTo("1.12");
        assertThat(filter.get("activeWithinDays").asInt()).isEqualTo(7);
        assertThat(filter.get("appVersionMax").isNull()).isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT detail FROM admin_audit_logs WHERE action = 'SEND_MARKETING_PUSH' AND target_id = ?",
                        String.class,
                        UUID.fromString(campaignId)))
                .isEqualTo("test=false targeted=" + now + " appVersionMin=1.12 activeWithinDays=7");
    }

    @Test
    @DisplayName("말이 안 되는 좁히기 조건은 수 보기와 보내기 모두 400 코드다")
    void rejectsMeaninglessNarrowingWithCodes() throws Exception {
        String operator = token(AdminRole.OPERATOR, AdminStatus.ACTIVE);
        consentingUser(false);

        ResponseEntity<String> reversed =
                get("/admin/v1/marketing-pushes/audience?appVersionMin=1.12&appVersionMax=1.9", operator);
        assertThat(reversed.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(json.readTree(reversed.getBody()).get("code").asText()).isEqualTo("APP_VERSION_RANGE_EMPTY");

        Map<String, Object> request = new HashMap<>(request("제목", "본문", false, 1));
        request.put("activeWithinDays", 7);
        request.put("inactiveForDays", 30);
        ResponseEntity<String> empty = post(operator, request);
        assertThat(empty.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(json.readTree(empty.getBody()).get("code").asText()).isEqualTo("ACTIVITY_RANGE_EMPTY");

        ResponseEntity<String> badVersion = get("/admin/v1/marketing-pushes/audience?appVersionMin=latest", operator);
        assertThat(json.readTree(badVersion.getBody()).get("code").asText()).isEqualTo("APP_VERSION_INVALID");
    }

    @Test
    @DisplayName("받은 사람이 푸시를 눌러 열면 한 번만 세고, 받지 않은 사람이 불러도 204이고 세지 않는다")
    void countsOpensOncePerRecipient() throws Exception {
        String operator = token(AdminRole.OPERATOR, AdminStatus.ACTIVE);
        UUID recipient = consentingUser(false);
        UUID outsider = nonConsentingUser(false);
        String campaignId = json.readTree(post(operator, request("열람", "본문", false, recipients(operator)))
                        .getBody())
                .get("id")
                .asText();
        drain();

        assertThat(open(recipient, campaignId).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(open(recipient, campaignId).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(open(outsider, campaignId).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(open(recipient, UUID.randomUUID().toString()).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(open(recipient, "not-a-uuid").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        assertThat(rowOf(operator, campaignId).get("opened").asLong()).isEqualTo(1);
    }

    /** 그 사람이 이 앱 버전으로 이벤트를 보냈고, 시험 시계의 오늘(UTC)에서 {@code daysAgo}일 전에 썼다. */
    private void usedApp(UUID userId, String appVersion, int daysAgo) {
        jdbc.update(
                """
                INSERT INTO analytics_events (id, client_event_id, user_id, name, occurred_at, app_version)
                VALUES (?, ?, ?, 'app_opened', NOW(), ?)
                """,
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId,
                appVersion);
        jdbc.update(
                "INSERT INTO user_daily_activity (user_id, day) VALUES (?, ?) ON CONFLICT DO NOTHING",
                userId,
                Date.valueOf(
                        LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).minusDays(daysAgo)));
    }

    private ResponseEntity<String> open(UUID userId, String campaignId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(userTokens.issueAccessToken(userId).value());
        return http.exchange(
                "/v1/marketing-pushes/" + campaignId + "/opens",
                HttpMethod.POST,
                new HttpEntity<>(headers),
                String.class);
    }

    private void drain() {
        while (deliverMarketingPushes.deliverNextBatch() > 0) {
            // 남은 사람이 없을 때까지 워커가 하는 일을 대신 돌린다.
        }
    }

    private long recipients(String token) throws Exception {
        return recipients(token, "");
    }

    private long recipients(String token, String query) throws Exception {
        return body(get("/admin/v1/marketing-pushes/audience" + query, token))
                .get("recipients")
                .asLong();
    }

    private JsonNode rowOf(String token, String campaignId) throws Exception {
        for (JsonNode row :
                body(get("/admin/v1/marketing-pushes?size=50", token)).get("content")) {
            if (row.get("id").asText().equals(campaignId)) {
                return row;
            }
        }
        throw new AssertionError("campaign " + campaignId + " is not in the history");
    }

    private static Map<String, Object> request(String title, String body, boolean test, long confirmCount) {
        return Map.of(
                "title",
                title,
                "body",
                body,
                "test",
                test,
                "confirmCount",
                confirmCount,
                "idempotencyKey",
                UUID.randomUUID().toString());
    }

    private UUID consentingUser(boolean testAccount) {
        UUID id = user(testAccount);
        jdbc.update(
                "INSERT INTO notification_settings (user_id, push_enabled, marketing_push_enabled, marketing_agreed_at)"
                        + " VALUES (?, TRUE, TRUE, ?)",
                id,
                Timestamp.from(Instant.parse("2026-09-01T00:00:00Z")));
        return id;
    }

    private UUID nonConsentingUser(boolean testAccount) {
        UUID id = user(testAccount);
        jdbc.update(
                "INSERT INTO notification_settings (user_id, push_enabled, marketing_push_enabled) VALUES (?, TRUE, TRUE)",
                id);
        return id;
    }

    private UUID user(boolean testAccount) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname, is_test) VALUES (?, 'Asia/Seoul', ?, ?)",
                id,
                "mpush-" + id.toString().substring(0, 8),
                testAccount);
        jdbc.update(
                "INSERT INTO push_device_tokens (id, user_id, provider, platform, environment, token)"
                        + " VALUES (?, ?, 'APNS', 'IOS', 'SANDBOX', ?)",
                UUID.randomUUID(),
                id,
                "mpush-" + UUID.randomUUID());
        users.add(id);
        return id;
    }

    private ResponseEntity<String> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private ResponseEntity<String> post(String token, Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(
                "/admin/v1/marketing-pushes", HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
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

    private String token(AdminRole role, AdminStatus status) {
        String email = "mpush-" + UUID.randomUUID() + "@omnime.test";
        UUID adminId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, ?)",
                adminId,
                email,
                role.name(),
                status.name());
        return adminTokens
                .issue(new Admin(adminId, email, "x", role, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }

    /** 내일 서울의 그 시각. 앞으로만 옮기므로 관리자 토큰의 만료가 지금보다 뒤다. */
    private static Instant seoulTomorrowAt(int hour, int minute) {
        return LocalDate.now(SEOUL)
                .plusDays(1)
                .atTime(LocalTime.of(hour, minute))
                .atZone(SEOUL)
                .toInstant();
    }
}
