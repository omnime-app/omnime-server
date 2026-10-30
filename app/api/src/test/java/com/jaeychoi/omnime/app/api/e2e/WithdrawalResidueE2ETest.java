package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;

/**
 * <b>탈퇴가 무엇을 남기는가.</b> 사용자에게 딸린 표마다 행을 하나씩 심고, 실제 탈퇴 API를 부른 뒤
 * 무엇이 남았는지 센다.
 *
 * <p>추론이 아니라 관측이다 — {@code WithdrawUser}가 무엇을 지우는지 읽어서 짐작하는 대신, 탈퇴
 * 전후의 행 수를 그대로 비교한다. <b>고치기 전에는 스물세 개 표가 전부 그대로였다</b>(1행 → 1행).
 *
 * <p>표를 두 무리로 나눈 것이 이 시험의 주장이다. 기록은 남기고 <b>살아 있는 장치</b>만 놓는다 —
 * 어느 쪽인지의 판단은 표마다 다르고, 그것을 여기서 못 박는다.
 *
 * <p>행을 SQL로 심는 이유는 표 스물몇 개를 각자의 실제 경로로 채우려면 OAuth 왕복과 AI 호출이
 * 필요하기 때문이다. 암호화해서 저장하는 두 표만은 저장소 포트로 심는다 — 가짜 암호문을 넣으면
 * 되읽는 쪽이 복호화에서 깨져, 시험이 탈퇴가 아니라 씨앗을 재는 것이 된다.
 */
class WithdrawalResidueE2ETest extends WithdrawE2ESupport {

    /**
     * <b>살아 있는 장치.</b> 지금도 무언가를 일으킬 수 있는 값들이라 탈퇴가 전부 놓아야 한다 —
     * 배달 주소, 서명 열쇠, 웹훅 비밀값, 앞으로의 판정 규칙.
     */
    private static final List<String> LIVE_CAPABILITY_TABLES = List.of(
            "automation_settings",
            "automation_source_overrides",
            "calendar_connections",
            "calendar_event_links",
            "integration_message_subscriptions",
            "integration_rooms",
            "push_device_tokens");

    /**
     * <b>남기기로 한 것.</b> 탈퇴를 삭제가 아니라 표시로 바꾼 이유가 이 표들이고, 여기서 하나라도
     * 줄면 그 결정이 조용히 뒤집힌 것이다.
     *
     * <p>{@code notification_settings}와 {@code integration_connections}는 행이 남되 내용이 바뀐다.
     * 그 둘의 사정은 각각 아래 시험이 따로 본다.
     */
    private static final List<String> RETAINED_TABLES = List.of(
            // 행동 기록이지 살아 있는 장치가 아니다. 내용을 담지 않고(무엇을 눌렀는지와 개수뿐)
            // 지금 무언가를 일으킬 수 있는 값도 아니라, 탈퇴를 삭제가 아니라 표시로 바꾼 결정이
            // 그대로 적용되는 쪽이다.
            "analytics_events",
            "assets",
            "inquiries",
            "integration_connections",
            "integration_received_messages",
            "interpretation_assets",
            "interpretation_job_messages",
            "interpretation_jobs",
            "interpretation_target_candidates",
            "interpretation_targets",
            "interpretations",
            // 메모장. 사용자가 적은 계획이라 일정과 같은 쪽이다 — 유예 안에 돌아오면 그대로 있어야 하고, 보관 기간이 끝나면
            // 사용자 행과 함께 지워진다(ON DELETE CASCADE).
            "memos",
            "notification_settings",
            "push_deliveries",
            "schedule_categories",
            "schedule_reminders",
            "schedules",
            "social_identities",
            "user_consents");

    @Autowired
    private IntegrationConnectionRepository connections;

    @Autowired
    private MessageSubscriptionRepository subscriptions;

    @Autowired
    private IntegrationRoomRepository rooms;

    @Test
    @DisplayName("탈퇴는 살아 있는 장치만 놓고 기록은 한 행도 줄이지 않는다")
    void withdrawalClearsLiveCapabilitiesAndKeepsEveryRecord() {
        UUID userId = newUser();
        try {
            seedEverything(userId);
            Map<String, Integer> liveBefore = countAll(LIVE_CAPABILITY_TABLES, userId);
            Map<String, Integer> retainedBefore = countAll(RETAINED_TABLES, userId);
            assertThat(liveBefore.values()).allMatch(count -> count == 1);
            assertThat(retainedBefore.values()).allMatch(count -> count == 1);

            assertThat(delete("/v1/me", bearer(accessTokenFor(userId))).getStatusCode())
                    .isEqualTo(HttpStatus.NO_CONTENT);

            assertThat(countAll(LIVE_CAPABILITY_TABLES, userId).values())
                    .as("살아 있는 장치는 하나도 남지 않아야 한다")
                    .allMatch(count -> count == 0);
            assertThat(countAll(RETAINED_TABLES, userId)).as("기록은 탈퇴 전과 같아야 한다").isEqualTo(retainedBefore);
            // 사용자 행 자체도 남는다. 표시만 붙는다.
            assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, userId))
                    .isEqualTo(1);
            assertThat(jdbc.queryForObject(
                            "SELECT deleted_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, userId))
                    .isTrue();
        } finally {
            purge(userId);
        }
    }

    /**
     * 알림 설정만 행을 지우지 않는다. {@code marketing_agreed_at}은 설정이 아니라 <b>광고성 정보
     * 수신에 동의했다는 증거</b>이고, 정보통신망법상 남겨야 하는 것이 바로 그 시각이다. 행을 지우면
     * 동의한 적이 있다는 사실 자체가 사라진다.
     */
    @Test
    @DisplayName("알림 설정은 행을 남기되 스위치를 전부 내리고 마케팅 동의 시각만 지킨다")
    void withdrawalSilencesNotificationSettingsWithoutLosingTheMarketingConsent() {
        UUID userId = newUser();
        try {
            jdbc.update(
                    """
                    INSERT INTO notification_settings (
                        user_id, push_enabled, requested_analysis_enabled,
                        event_reminder_enabled, held_request_enabled, marketing_push_enabled, marketing_agreed_at)
                    VALUES (?, TRUE, TRUE, TRUE, TRUE, TRUE, TIMESTAMPTZ '2026-03-01T00:00:00Z')
                    """,
                    userId);

            delete("/v1/me", bearer(accessTokenFor(userId)));

            Map<String, Object> stored =
                    jdbc.queryForMap("SELECT * FROM notification_settings WHERE user_id = ?", userId);
            assertThat(stored.get("push_enabled")).isEqualTo(false);
            assertThat(stored.get("requested_analysis_enabled")).isEqualTo(false);
            assertThat(stored.get("event_reminder_enabled")).isEqualTo(false);
            assertThat(stored.get("held_request_enabled")).isEqualTo(false);
            assertThat(stored.get("marketing_push_enabled")).isEqualTo(false);
            assertThat(stored.get("marketing_agreed_at"))
                    .as("동의 시각은 설정이 아니라 증거다. 스위치를 내리는 것과 함께 지워서는 안 된다")
                    .isNotNull();
        } finally {
            purge(userId);
        }
    }

    /**
     * 연동 행은 남는다. {@code integration_received_messages}가 {@code ON DELETE CASCADE}로 매달려
     * 있고 거기에 다시 {@code interpretation_jobs}가 매달려 있어, 행을 지우면 남기기로 한 해석 기록이
     * 함께 사라지기 때문이다. 대신 그 행이 아무것도 일으키지 못하게 만든다.
     */
    @Test
    @DisplayName("연동은 행을 남기되 제공자 토큰을 폐기하고 재동의 상태로 내려 갱신 대상에서 빠진다")
    void withdrawalRevokesTheIntegrationInsteadOfDeletingIt() {
        UUID userId = newUser();
        try {
            oauth.clear();
            UUID connectionId = seedConnection(userId);
            rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-1", "팀 채널")));
            subscriptions.saveAll(List.of(MessageSubscription.create(connectionId, "sub-1", "sub-secret")));

            delete("/v1/me", bearer(accessTokenFor(userId)));

            assertThat(connections.findById(connectionId))
                    .as("행은 남는다 — 지우면 매달린 기록이 함께 사라진다")
                    .isPresent()
                    .get()
                    .extracting(IntegrationConnection::status)
                    .isEqualTo(IntegrationConnectionStatus.NEEDS_RECONSENT);
            assertThat(oauth.revoked())
                    .as("제공자 쪽 토큰은 실제로 폐기를 요청했어야 한다")
                    .containsExactly("slack:access-token-" + userId);
            assertThat(rooms.findAllByConnectionId(connectionId))
                    .as("고른 방이 없으면 웹훅이 몇 달 뒤에 들어와도 그 메시지는 버려진다")
                    .isEmpty();
            assertThat(subscriptions.findAllByConnectionId(connectionId)).isEmpty();
        } finally {
            purge(userId);
        }
    }

    /**
     * 탈퇴는 유예 동안 닉네임과 소셜 신원을 그대로 둔다. 같은 소셜 계정의 새 가입을 막고, 그 안에 다시
     * 로그인하면 되돌릴 것 없이 복구한다. 지우는 것은 유예가 끝난 뒤의 익명화다.
     */
    @Test
    @DisplayName("탈퇴는 유예 동안 닉네임과 소셜 신원을 그대로 두고 표시만 남긴다")
    void withdrawalKeepsTheUniqueColumnsDuringTheGracePeriod() {
        UUID userId = newUser();
        try {
            jdbc.update(
                    "INSERT INTO social_identities (id, user_id, provider, subject, email) VALUES (?, ?, ?, ?, ?)",
                    UUID.randomUUID(),
                    userId,
                    "KAKAO",
                    "kakao-subject-" + userId,
                    "someone@example.com");
            String nicknameBefore =
                    jdbc.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, userId);

            delete("/v1/me", bearer(accessTokenFor(userId)));

            String subject = jdbc.queryForObject(
                    "SELECT subject FROM social_identities WHERE user_id = ?", String.class, userId);
            String email =
                    jdbc.queryForObject("SELECT email FROM social_identities WHERE user_id = ?", String.class, userId);
            String nickname = jdbc.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, userId);
            Boolean marked =
                    jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, userId);

            assertThat(subject).isEqualTo("kakao-subject-" + userId);
            assertThat(email).isEqualTo("someone@example.com");
            assertThat(nickname).isEqualTo(nicknameBefore);
            assertThat(marked).isTrue();
        } finally {
            purge(userId);
        }
    }

    private Map<String, Integer> countAll(List<String> tables, UUID userId) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        tables.forEach(table -> counts.put(table, count(table, userId)));
        return counts;
    }

    /** 표마다 사용자에게 닿는 경로가 다르다. 직접 {@code user_id}가 없으면 FK를 타고 올라간다. */
    private int count(String table, UUID userId) {
        String where =
                switch (table) {
                    case "analytics_events",
                            "automation_source_overrides",
                            "assets",
                            "automation_settings",
                            "inquiries",
                            "integration_connections",
                            "interpretation_job_messages",
                            "interpretation_jobs",
                            "interpretations",
                            "memos",
                            "notification_settings",
                            "push_deliveries",
                            "push_device_tokens",
                            "schedule_categories",
                            "schedules",
                            "social_identities",
                            "user_consents" -> "user_id = ?";
                    case "integration_message_subscriptions",
                            "integration_received_messages",
                            "integration_rooms" -> "connection_id IN (SELECT id FROM integration_connections WHERE user_id = ?)";
                    case "interpretation_assets",
                            "interpretation_targets",
                            "interpretation_target_candidates" -> "interpretation_id IN (SELECT id FROM interpretations WHERE user_id = ?)";
                    case "schedule_reminders" -> "schedule_id IN (SELECT id FROM schedules WHERE user_id = ?)";
                        // 서명 비밀값이 든 연결 — 연결 행은 남고 비밀값만 비운다.
                    case "calendar_connections" -> "user_id = ? AND mark_secret IS NOT NULL";
                        // 서버가 읽는 캘린더의 이어진 이음. 기기 짝은 일정과 함께 남는다.
                    case "calendar_event_links" -> "state = 'LINKED' AND connection_id IN"
                            + " (SELECT id FROM calendar_connections WHERE user_id = ? AND reader = 'SERVER')";
                    default -> throw new IllegalArgumentException("unmapped table: " + table);
                };
        return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE " + where, Integer.class, userId);
    }

    /**
     * 토큰을 암호화해서 저장하는 표라 저장소 포트로 심는다. SQL로 가짜 암호문을 넣으면 되읽는 쪽이
     * 복호화에서 깨진다.
     */
    private UUID seedConnection(UUID userId) {
        IntegrationConnection saved = connections.save(new IntegrationConnection(
                UUID.randomUUID(),
                userId,
                java.util.UUID.randomUUID(),
                "slack",
                "slack-team-" + userId,
                "someone@example.com",
                "팀 워크스페이스",
                IntegrationConnectionStatus.CONNECTED,
                "access-token-" + userId,
                "refresh-token-" + userId,
                Instant.now().plusSeconds(3600),
                Instant.now().plusSeconds(86400),
                Instant.now(),
                null,
                null));
        return saved.id();
    }

    private void seedEverything(UUID userId) {
        UUID categoryId = UUID.randomUUID();
        UUID scheduleId = UUID.randomUUID();
        UUID interpretationId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        UUID connectionId = seedConnection(userId);
        UUID receivedMessageId = UUID.randomUUID();

        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-1", "팀 채널")));
        subscriptions.saveAll(List.of(MessageSubscription.create(connectionId, "sub-1", "sub-secret")));

        jdbc.update(
                "INSERT INTO assets (id, user_id, type, object_key, mime_type, size_bytes) VALUES (?, ?, 'IMAGE', ?, 'image/png', 1)",
                assetId,
                userId,
                "uploads/" + assetId + ".png");
        jdbc.update(
                "INSERT INTO automation_settings (user_id, default_mode, minimum_confidence) VALUES (?, 'MANUAL', 0.8)",
                userId);
        jdbc.update(
                "INSERT INTO automation_source_overrides (user_id, source_kind, mode) VALUES (?, 'slack', 'AUTO')",
                userId);
        jdbc.update(
                "INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, mark_secret, connected_at)"
                        + " VALUES (gen_random_uuid(), ?, 'apple_local', 'DEVICE', 'TWO_WAY', ?, NOW())",
                userId,
                "sync-secret");
        jdbc.update("INSERT INTO notification_settings (user_id) VALUES (?)", userId);
        jdbc.update(
                "INSERT INTO push_device_tokens (id, user_id, provider, platform, environment, token) VALUES (?, ?, 'APNS', 'IOS', 'SANDBOX', ?)",
                UUID.randomUUID(),
                userId,
                "residue-device-token-" + userId);
        jdbc.update(
                "INSERT INTO push_deliveries (user_id, notification_key) VALUES (?, ?)",
                userId,
                "requested_analysis:x");
        jdbc.update(
                "INSERT INTO inquiries (id, user_id, category, title, content) VALUES (?, ?, 'ETC', '제목', '본문')",
                UUID.randomUUID(),
                userId);
        jdbc.update(
                "INSERT INTO memos (id, user_id, text_enc, written_at) VALUES (?, ?, '\\x01'::bytea, NOW())",
                UUID.randomUUID(),
                userId);
        jdbc.update(
                "INSERT INTO analytics_events (id, client_event_id, user_id, name, occurred_at) VALUES (?, ?, ?, 'add_button_expanded', NOW())",
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId);
        jdbc.update(
                "INSERT INTO user_consents (id, user_id, type, agreed, policy_version, agreed_at) VALUES (?, ?, 'TERMS', TRUE, 'v1', NOW())",
                UUID.randomUUID(),
                userId);
        jdbc.update(
                "INSERT INTO social_identities (id, user_id, provider, subject) VALUES (?, ?, 'KAKAO', ?)",
                UUID.randomUUID(),
                userId,
                "kakao-" + userId);
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color) VALUES (?, ?, '일', '#FFFFFF')",
                categoryId,
                userId);
        jdbc.update(
                "INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, status, category_id) VALUES (?, ?, '\\x01'::bytea, NOW(), 'Asia/Seoul', 'CONFIRMED', ?)",
                scheduleId,
                userId,
                categoryId);
        jdbc.update(
                "INSERT INTO schedule_reminders (id, schedule_id, minutes_before) VALUES (?, ?, 30)",
                UUID.randomUUID(),
                scheduleId);
        jdbc.update(
                """
                INSERT INTO interpretations (id, user_id, confidence, status, original_message_enc, proposed_title_enc)
                VALUES (?, ?, 0.9, 'PENDING', '\\x01'::bytea, '\\x01'::bytea)
                """,
                interpretationId,
                userId);
        jdbc.update(
                "INSERT INTO interpretation_assets (interpretation_id, asset_id, position) VALUES (?, ?, 0)",
                interpretationId,
                assetId);
        jdbc.update(
                "INSERT INTO interpretation_targets (interpretation_id, schedule_id, position) VALUES (?, ?, 0)",
                interpretationId,
                scheduleId);
        jdbc.update(
                "INSERT INTO interpretation_target_candidates (interpretation_id, schedule_id, position) VALUES (?, ?, 0)",
                interpretationId,
                scheduleId);
        UUID calendarConnectionId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, status, connected_at)"
                        + " VALUES (?, ?, 'naver_calendar', 'SERVER', 'IMPORT_ONLY', 'CONNECTED', NOW())",
                calendarConnectionId,
                userId);
        jdbc.update(
                "INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_event_id, origin, state,"
                        + " remote_version, last_synced_at) VALUES (?, ?, ?, 'evt-1', 'IMPORTED', 'LINKED', 'v1', NOW())",
                UUID.randomUUID(),
                calendarConnectionId,
                scheduleId);
        jdbc.update(
                """
                INSERT INTO integration_received_messages
                    (id, connection_id, external_room_id, external_message_id, body_enc,
                     occurred_at, received_at, screening_status)
                VALUES (?, ?, 'room-1', 'msg-1', '\\x01'::bytea, NOW(), NOW(), 'INTERPRET')
                """,
                receivedMessageId,
                connectionId);
        UUID jobId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO interpretation_jobs
                    (id, user_id, input_source, source_connection_id, source_room_id, source_bundle_id,
                     status, attempts, created_at)
                VALUES (?, ?, 'slack', ?, 'room-1', ?, 'DONE', 1, NOW())
                """,
                jobId,
                userId,
                connectionId,
                UUID.randomUUID());
        jdbc.update(
                """
                INSERT INTO interpretation_job_messages
                    (id, job_id, user_id, seq, text_enc, sent_at, source_message_id, speaker)
                VALUES (?, ?, ?, 0, '\\x01'::bytea, NOW(), ?, 'A')
                """,
                UUID.randomUUID(),
                jobId,
                userId,
                receivedMessageId);
    }
}
