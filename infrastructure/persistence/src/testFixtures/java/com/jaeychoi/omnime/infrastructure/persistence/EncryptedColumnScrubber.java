package com.jaeychoi.omnime.infrastructure.persistence;

import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 운영 사본 연습(설계 14절 L6)의 ③ — 로컬에 복원한 운영 사본에서 <b>사람에 대한 값을 모두 가짜로</b> 바꾼다. 잠근 칸({@code *_enc})은 시험 열쇠로 잠근
 * 가짜 값으로 덮고(원래 값을 풀지 않는다 — 운영 열쇠는 필요 없고 쓰지도 않는다), 평문 칸은 뜻이 남는 가짜 값으로 덮거나 비우고, 남이 쓴 글이 통째로 든 표는
 * 줄째 지운다. 그 뒤로는 시험 열쇠로 뜬 서버가 이 사본을 읽을 수 있다(응답 대조 L4를 사본 회원 전체로).
 *
 * <p><b>칸마다 분류가 정해져 있어야 한다(fail-closed).</b> 글을 담을 수 있는 칸(text·varchar·char·json·jsonb·bytea·글 배열·vector) 전부를
 * information_schema에서 읽어 아래 분류와 맞춘다. 분류 안 된 칸이 하나라도 있으면 아무것도 바꾸지 않고 멈춘다 — 새 칸이 진짜 값을 품은 채 사본에
 * 남는 일을 막는다. <b>칸이나 표를 더한 마이그레이션은 여기에 줄을 더한다</b>(시험 {@code EncryptedColumnScrubberTest}가 끝까지 올린 스키마로 확인한다).
 * 분류는 셋이다.
 *
 * <ul>
 *   <li><b>덮기</b> — 잠근 칸: {@link Rule#TEXT}·{@link Rule#JSON_EMPTY_ARRAY}·{@link Rule#CLEAR}·{@link Rule#SECRET}. 평문 칸:
 *       {@link Rule#PLAIN_TEXT}(뜻이 남는 가짜 값 — 닉네임은 {@code 회원 N}), {@link Rule#PLAIN_NULL}, {@link Rule#JSON_EMPTY_OBJECT},
 *       {@link Rule#ROSTER_NAMES}(근무표 규칙 JSON 안의 근무·포지션 이름).
 *   <li><b>줄 지우기</b> — {@link #DROPPED_TABLES}. 재설계와 상관없고 남이 쓴 글·연락처·기기 토큰이 통째로 든 표.
 *   <li><b>구조 값</b> — {@link #STRUCTURAL}. 개인정보가 아닌 상태·코드·enum·id 글·시간대·운영자가 쓴 공개물. 까닭을 한 줄씩 단다.
 * </ul>
 *
 * <p><b>같은 원래 값 → 같은 가짜 값.</b> {@link Rule#PLAIN_TEXT}는 묶음(family)마다 대응표를 두고, 한 번 본 값은 같은 가짜 값으로 바꾼다 — 메신저 방
 * id가 {@code integration_rooms}·{@code interpretations}·{@code schedules}에 함께 있어 조인·대조에 쓰이는 관계가 그대로 남는다. 다른 원래 값은
 * 다른 가짜 값이라 유일 제약도 지켜진다. 가짜 값이 칸 길이를 넘으면 멈춘다.
 *
 * <p><b>운영 사본 표식이 있는 로컬 DB에만 돈다.</b> 주소가 {@code localhost}·{@code 127.0.0.1}이어야 하고({@link #requireLocal}), 데이터베이스
 * 주석이 {@link #REHEARSAL_MARKER}여야 한다(02-restore.sh가 남긴다). 같은 포트에 운영으로 가는 터널이 열려 있어도 그 DB에는 표식이 없어 쓰기 전에 멈춘다.
 */
public final class EncryptedColumnScrubber {

    /** 02-restore.sh가 복원한 사본에 남기는 데이터베이스 주석. 이것이 없으면 아무것도 쓰지 않는다. */
    public static final String REHEARSAL_MARKER = "omnime-rehearsal";

    /** 몇 줄마다 모아 보낼지. 큰 표에서 한 번에 다 모으면 메모리가 찬다. */
    static final int BATCH_ROWS = 2_000;

    enum Rule {
        /** 잠근 사람 글 → 시험 열쇠로 잠근 {@code "<뜻> <번호>"}. */
        TEXT,
        /** 잠근 JSON(서버가 읽는다) → 잠근 빈 배열. */
        JSON_EMPTY_ARRAY,
        /** 잠근 구조 칸(제안의 중간물) → NULL. */
        CLEAR,
        /** 잠근 연동 열쇠·초대·공유 토큰 → 쓸 수 없는 가짜 값(사본에서 바깥에 닿지 않게). */
        SECRET,
        /** 평문 → 묶음별 결정적 가짜 값. */
        PLAIN_TEXT,
        /** 평문 → NULL(비어도 되는 칸만 — NOT NULL이면 멈춘다). */
        PLAIN_NULL,
        /** 평문 JSON → {@code {}}. */
        JSON_EMPTY_OBJECT,
        /** 근무표 규칙 JSON → 근무·포지션 이름만 {@code 근무 N}·{@code 포지션 N}으로(id·시각·인원은 그대로 — 재설계 A가 옮기는 대상). */
        ROSTER_NAMES,
        /**
         * 계산 충돌 요약 JSON → 서버가 만든 글 속 근무 이름만 {@link #ROSTER_NAMES}와 같은 가짜 이름({@code 근무 N}, 그 근무표 규칙의 차례)으로.
         * 규칙에 없는 이름도 "가능한 멤버" 줄에서 찾아 {@code 옛 근무 N}으로 바꾼다 — 회원이 지은 이름이 남지 않게. 조건 종류·값은 그대로.
         */
        SOLVE_CONFLICT_NAMES,
        /** 개인정보 아님 — {@link #STRUCTURAL}에 까닭과 함께. */
        STRUCTURAL
    }

    /** 칸 하나의 처리. {@code family}·{@code format}은 {@link Rule#PLAIN_TEXT}만 쓴다({@code format}의 {@code %d}가 묶음 안 번호). */
    record Plan(Rule rule, String family, String format) {}

    /**
     * 줄째 지우는 표(재설계 밖). 지우는 차례대로 — 딸린 표부터. 남는 표가 이 표를 CASCADE·SET NULL로 가리키면 멈춘다(지우기가 남는 표를 몰래
     * 바꾸지 않게). 대화 기록·받은 메시지·문의·신고 글·운영 기록·분석 이벤트·로그인 계정·푸시 토큰.
     */
    public static final List<String> DROPPED_TABLES = List.of(
            "interpretation_job_messages",
            "interpretation_job_answers",
            "interpretation_job_views",
            "integration_poll_outbox",
            "integration_received_messages",
            "integration_poll_seen_posts",
            "ai_pending_actions",
            "ai_conversation_messages",
            "support_progress_notes",
            "support_investigations",
            "support_cases",
            "inquiries",
            "reporter_messages",
            "withdrawal_feedback",
            "ops_operators",
            "analytics_events",
            "admin_audit_logs",
            // 소셜 로그인 계정(이메일·제공자 subject). 사본 서버는 로그인하지 않는다 — 응답 대조는 발급한 토큰으로 부른다.
            "social_identities",
            "push_device_tokens");

    /** 칸(표.칸) → 처리. 지우는 표의 칸은 여기 없다. */
    static final Map<String, Plan> RULES = new LinkedHashMap<>();

    /** 구조 값 칸 → 까닭(개인정보가 아닌 이유). {@link #RULES}에도 {@link Rule#STRUCTURAL}로 들어 있다. */
    public static final Map<String, String> STRUCTURAL = new LinkedHashMap<>();

    static {
        // ---------------------------------------------------------------- 덮기: 잠근 칸
        sealed(
                Rule.TEXT,
                "interpretations.original_message_enc",
                "interpretations.proposed_title_enc",
                "interpretations.proposed_new_title_enc",
                "interpretations.proposed_description_enc",
                "interpretations.proposed_location_enc",
                "memos.text_enc",
                "roster_requests.note_enc",
                "roster_swaps.message_enc",
                "roster_templates.name_enc",
                "rosters.title_enc",
                "rosters.location_enc",
                "rosters.notes_enc",
                "schedule_course_stops.title_enc",
                "schedule_course_stops.location_enc",
                "schedule_course_stops.memo_enc",
                "schedule_occurrence_overrides.title_enc",
                "schedule_occurrence_overrides.location_enc",
                "schedule_share_links.label_enc",
                "schedule_steps.title_enc",
                "schedules.title_enc",
                "schedules.description_enc",
                "schedules.location_enc",
                "shift_overtimes.note_enc",
                "team_time_polls.title_enc",
                "team_time_polls.location_enc",
                "team_time_polls.notes_enc",
                "teams.name_enc",
                "teams.description_enc");
        sealed(Rule.JSON_EMPTY_ARRAY, "schedule_edit_history.changes_enc");
        sealed(
                Rule.CLEAR,
                "interpretations.asked_team_settings_enc",
                "interpretations.cancelled_copies_enc",
                "interpretations.course_before_enc",
                "interpretations.course_edits_enc",
                "interpretations.proposed_category_miss_enc",
                "interpretations.proposed_course_enc",
                "interpretations.proposed_settings_enc",
                "interpretations.proposed_steps_enc",
                "interpretations.result_enc",
                "interpretations.step_edits_enc",
                "interpretations.steps_before_enc",
                "interpretations.target_reference_enc",
                // 다시 보낼 알림 내용 — 사본 서버가 진짜 사람에게 다시 보내지 않게 비운다.
                "push_deliveries.payload_enc");
        sealed(
                Rule.SECRET,
                "calendar_connections.credential_enc",
                "integration_connections.access_token_enc",
                "integration_connections.refresh_token_enc",
                "integration_message_subscriptions.secret_enc",
                "schedule_share_links.token_enc",
                "team_invites.token_enc",
                "team_invites.code_enc");

        // ---------------------------------------------------------------- 덮기: 평문 칸(같은 묶음 = 같은 값끼리 같은 가짜 값)
        plain("nickname", "회원 %d", "users.nickname");
        plain("reason", "사유 %d", "users.suspension_reason", "entitlement_grants.reason");
        plain("admin-email", "admin%d@example.invalid", "admins.email");
        // 로그인할 수 없는 값(bcrypt 모양이 아님).
        plain("admin-password", "!scrubbed-%d", "admins.password_hash");
        plain("email", "member%d@example.invalid", "integration_connections.email");
        plain("external-account", "account-%d", "integration_connections.external_account_id");
        plain("account-label", "계정 %d", "integration_connections.account_label", "calendar_connections.account_label");
        plain("subscription", "subscription-%d", "integration_message_subscriptions.external_subscription_id");
        // 메신저 방 id — 방 표·폴링 방·해석·작업·일정이 같은 값으로 잇는다. 재설계가 LOWER(room_id)로 맞추므로 대소문자를 접어 같은 방으로 본다.
        plain(
                "room",
                "room-%d",
                "integration_rooms.external_room_id",
                "integration_poll_rooms.external_room_id",
                "interpretations.source_room_id",
                "interpretation_jobs.source_room_id",
                "schedules.source_room_id",
                // 재설계 E: 일정의 메신저 출처가 출처 곁 줄로 옮겼다(옛 칸은 옮기기 전 사본에 있다).
                "schedule_origins.room_id");
        plain(
                "room-name",
                "방 %d",
                "integration_rooms.name",
                "interpretations.source_room_name",
                "schedules.source_channel_name",
                "schedule_origins.channel_name");
        plain("message", "message-%d", "schedules.source_external_message_id", "schedule_origins.external_message_id");
        plain(
                "calendar-id",
                "calendar-%d",
                "calendar_connection_calendars.external_calendar_id",
                "calendar_event_links.external_calendar_id");
        plain("calendar-name", "캘린더 %d", "calendar_connection_calendars.name");
        plain("calendar-event", "event-%d", "calendar_event_links.external_event_id");
        // 근무 시간대 이름 — 개인 근무 일정의 shift_name이 그 복사라 같은 묶음. 재설계 A 뒤의 shift_types는 근무표 시간대도 들고, 그 줄은
        // 덮은 뒤 규칙 JSON과 같은 차례 이름(근무 N)으로 다시 쓴다(rosterTableNames). 옮기기 전 사본은 category_shift_types다.
        plain(
                "shift-name",
                "근무 %d",
                "category_shift_types.name",
                "shift_types.name",
                "shift_type_history.name",
                "schedules.shift_name");
        // varchar(10) — 빈칸 없이 짧게(종류99999까지 7자).
        plain("category-name", "종류%d", "schedule_categories.name");
        // 모임장이 넣은 비회원 이름(근무표 임시 멤버, 11-04) — 사람 이름이라 가짜 값으로. 근무표 안 유일이 남는다(같은 값 → 같은 가짜 값).
        plain("roster-guest", "임시 %d", "roster_member_guests.name");
        plain("store-notification", "notification-%d", "store_notifications.notification_id");
        plain("object-key", "scrubbed/asset-%d", "assets.object_key");
        // 앱스토어 거래 id — 알림·구매·구독 상태가 같은 값으로 잇는다.
        plain(
                "store-transaction",
                "tx-%d",
                "store_notifications.original_transaction_id",
                "store_purchases.original_transaction_id",
                "store_purchases.transaction_id",
                "store_subscription_states.original_transaction_id");
        for (String column : List.of(
                // 옛 행에만 있을 수 있는 모델 요청 원문(지금 저장 경로는 넣지 않는다).
                "interpretations.request",
                // 정할 때 대상·후보의 시각. 비어 있으면 수락 때 견주지 않는다(이 칸 이전 제안과 같다).
                "interpretations.target_snapshots",
                // 실패 메시지에 받은 글이 섞일 수 있다.
                "interpretation_jobs.last_error",
                // 아이폰 캘린더 서명 비밀값. 비어 있으면 다음 동기화가 새로 만든다.
                "calendar_connections.mark_secret",
                // 바깥 캘린더의 변경 표시(ETag). 비어 있으면 다음 동기화가 다시 받는다.
                "calendar_event_links.remote_version")) {
            put(column, new Plan(Rule.PLAIN_NULL, null, null));
        }
        // 어댑터가 쓰지 않는 칸(기본 '{}'). 옛 행에 무엇이 들었을지 몰라 비운다.
        put("assets.metadata", new Plan(Rule.JSON_EMPTY_OBJECT, null, null));
        put("rosters.rules", new Plan(Rule.ROSTER_NAMES, null, null));
        put("roster_templates.body", new Plan(Rule.ROSTER_NAMES, null, null));
        // 재설계 A: 규칙 JSON의 포지션이 표로 — 이름은 JSON 때와 같은 규칙(차례 번호, 포지션 N · PN)으로.
        put("roster_positions.name", new Plan(Rule.ROSTER_NAMES, null, null));
        put("roster_positions.short_name", new Plan(Rule.ROSTER_NAMES, null, null));
        put("roster_solve_runs.conflict", new Plan(Rule.SOLVE_CONFLICT_NAMES, null, null));

        // ---------------------------------------------------------------- 구조 값(개인정보 아님)
        structural("관리자 역할·상태 enum", "admins.role", "admins.status");
        structural(
                "Omni 대화의 채널·참조 종류와 짧은 참조 키(서버가 매긴 것)",
                "ai_conversations.channel",
                "ai_conversation_refs.kind",
                "ai_conversation_refs.ref");
        structural(
                "운영자가 올린 지시문과 그 이름·버전·해시(회원 글 아님)",
                "ai_prompt_activations.prompt_key",
                "ai_prompt_activations.version",
                "ai_prompt_versions.body",
                "ai_prompt_versions.body_sha256",
                "ai_prompt_versions.prompt_key",
                "ai_prompt_versions.version");
        structural("AI 사용 기록의 모델 이름·지시문 키", "ai_usage_records.model", "ai_usage_records.prompt");
        structural(
                "앱 버전 정책(공개 값)",
                "app_version_policies.latest_version",
                "app_version_policies.minimum_version",
                "app_version_policies.platform");
        structural("파일 종류·상태 enum", "assets.mime_type", "assets.status", "assets.type");
        structural(
                "자동화 모드·출처 종류 enum",
                "automation_settings.default_mode",
                "automation_source_overrides.mode",
                "automation_source_overrides.source_kind");
        structural("운영 금칙어 목록", "banned_words.category", "banned_words.word");
        structural(
                "캘린더 연결의 제공자·읽는 쪽·방향·상태·자격 종류 enum",
                "calendar_connections.credential_kind",
                "calendar_connections.direction",
                "calendar_connections.provider_key",
                "calendar_connections.reader",
                "calendar_connections.status");
        structural("캘린더 이음의 출처·상태 enum", "calendar_event_links.origin", "calendar_event_links.state");
        structural("근무 기호(1~3자, D·E·N)와 색", "category_shift_types.code", "category_shift_types.color");
        structural(
                "재설계 A의 근무 시간대·근무표 규칙 표: 근무 기호·색, 규칙 안의 근무·포지션 id(앱이 정한 열쇠), 조건·짝 종류·공휴일 방식 enum",
                "shift_types.code",
                "shift_types.color",
                "shift_types.rule_id",
                "shift_type_history.code",
                "shift_type_history.color",
                "roster_positions.rule_id",
                "roster_conditions.type",
                "roster_pairs.kind",
                "rosters.holiday_mode");
        structural(
                "앱 색 테마(공개 값)",
                "color_themes.accent",
                "color_themes.accent_pressed",
                "color_themes.background",
                "color_themes.border",
                "color_themes.brightness",
                "color_themes.fill",
                "color_themes.holiday",
                "color_themes.id",
                "color_themes.name",
                "color_themes.on_accent",
                "color_themes.saturday",
                "color_themes.surface",
                "color_themes.text_primary",
                "color_themes.text_secondary",
                "color_themes.text_tertiary",
                "color_themes.tier");
        structural("권한 종류 enum", "entitlement_grants.entitlement");
        structural(
                "공휴일(공개 값)",
                "holiday_rules.country",
                "holiday_rules.name",
                "holiday_year_coverage.country",
                "holiday_year_coverage.status",
                "holidays.country",
                "holidays.name");
        structural(
                "메신저 연결의 제공자·상태·끊는 까닭 enum",
                "integration_connections.disconnect_reason",
                "integration_connections.provider_key",
                "integration_connections.status");
        structural("구독 상태 enum", "integration_message_subscriptions.status");
        structural(
                "연동 제공자 목록과 안내 문구(공개 값)",
                "integration_providers.consent_notice",
                "integration_providers.display_name",
                "integration_providers.kind",
                "integration_providers.logo_url",
                "integration_providers.provider_key",
                "integration_providers.requirement_notice");
        structural(
                "해석 작업의 상태·출처·목적·실패 코드 enum",
                "interpretation_jobs.failure_reason",
                "interpretation_jobs.input_source",
                "interpretation_jobs.purpose",
                "interpretation_jobs.status");
        structural(
                "운영자가 정한 관련성 기준 문장과 그 임베딩",
                "interpretation_relevance_anchors.embedding",
                "interpretation_relevance_anchors.kind",
                "interpretation_relevance_anchors.model",
                "interpretation_relevance_anchors.text");
        structural(
                "해석의 종류·상태·검토 까닭·반복 규칙·모델 이름 등 enum과 코드",
                "interpretations.change_unclear_reason",
                "interpretations.model",
                "interpretations.prompt_version",
                "interpretations.proposed_kind",
                "interpretations.proposed_recurrence",
                "interpretations.proposed_recurrence_weekdays",
                "interpretations.review_reason",
                "interpretations.source_provider_key",
                "interpretations.status",
                "interpretations.steps_after_state",
                "interpretations.type");
        structural("참여 답 카드가 읽은 답 — JOIN·DECLINE 둘뿐", "interpretations.proposed_answer");
        structural(
                "운영자가 보낸 광고 푸시 문구·상태·대상 앱 버전 범위(회원 글 아님)",
                "marketing_push_campaigns.app_version_max",
                "marketing_push_campaigns.app_version_min",
                "marketing_push_campaigns.body",
                "marketing_push_campaigns.idempotency_key",
                "marketing_push_campaigns.status",
                "marketing_push_campaigns.title",
                "marketing_push_recipients.status");
        structural(
                "공지·약관·공지 이미지(공개물)",
                "notice_images.mime_type",
                "notice_images.object_key",
                "notice_images.status",
                "notice_images.url",
                "notices.content",
                "notices.title",
                "policies.content",
                "policies.type",
                "policies.version");
        structural("종류 추천의 지시문 버전", "proposal_category_recommendations.prompt_version");
        structural(
                "알림 중복 막기 키(알림 종류·대상 id·시각)와 다시 보내기 상태·갈래 enum",
                "push_deliveries.notification_key",
                "push_deliveries.status",
                "push_deliveries.category");
        structural(
                "신고의 까닭·처리·상태·대상 종류 enum(글은 reporter_messages — 지움)",
                "reports.reason",
                "reports.resolution",
                "reports.status",
                "reports.target_type");
        structural(
                "근무표 규칙 안의 근무·포지션 id와 칸·요청·대안의 상태·출처 enum(옮기기 전 roster_assignments, 뒤 게시본·다듬기·되돌리기 칸)",
                "roster_asks.position_id",
                "roster_asks.shift_id",
                "roster_asks.status",
                "roster_assignments.origin",
                "roster_assignments.position_id",
                "roster_assignments.shift_id",
                "roster_cells.origin",
                "roster_draft_cells.origin",
                "roster_draft_undo_cells.origin",
                "roster_day_demands.position_id",
                "roster_day_demands.shift_id",
                "roster_members.joined",
                "roster_members.position_ids",
                "roster_request_days.kind",
                "roster_request_days.shift_id",
                "roster_swap_cells.position_id",
                "roster_swap_cells.shift_id",
                "roster_swap_cells.side",
                "roster_swap_invitees.answer",
                "roster_swap_shift_alerts.shift_id",
                "roster_swaps.closed_reason",
                "roster_swaps.kind",
                "roster_swaps.status");
        structural(
                "계산 대안의 칸(사람 id·날·근무 id)·점수·지문·성격 enum",
                "roster_candidates.applied_hash",
                "roster_candidates.assignments",
                "roster_candidates.candidate_character",
                "roster_candidates.previous_assignments",
                "roster_candidates.scores");
        structural(
                "계산의 종류·상태·결과 enum, 입력 지문, 모자람(날·근무 id·사람 id·수)과 실패 코드",
                "roster_solve_runs.draft_hash",
                "roster_solve_runs.failure",
                "roster_solve_runs.input_hash",
                "roster_solve_runs.kind",
                "roster_solve_runs.outcome",
                "roster_solve_runs.relax_type",
                "roster_solve_runs.shortages",
                "roster_solve_runs.status",
                "roster_solve_runs.triggered_by");
        structural("근무표 방식·상태 enum과 시간대", "rosters.mode", "rosters.status", "rosters.timezone");
        structural(
                "종류의 기본 키·색·성격 enum",
                "schedule_categories.built_in_key",
                "schedule_categories.color",
                "schedule_categories.type");
        structural("수정 기록 종류 enum", "schedule_edit_history.kind");
        structural(
                "공유 역할·가린 칸 enum",
                "schedule_members.hidden_fields",
                "schedule_members.role",
                "schedule_share_links.hidden_fields",
                "schedule_share_links.role");
        structural(
                "공유·초대 토큰의 해시(되돌릴 수 없음, 유일 제약 — 원래 토큰은 SECRET으로 덮는다)",
                "schedule_share_links.token_hash",
                "team_invites.code_hash",
                "team_invites.token_hash");
        structural(
                "일정의 색·출처·상태·반복 규칙·근무 기호 enum과 시간대",
                "schedules.color",
                "schedules.deleted_via",
                "schedules.milestone_days",
                "schedules.recurrence_rule",
                "schedules.recurrence_weekdays",
                "schedules.shift_code",
                "schedules.shift_color",
                "schedules.source",
                "schedules.source_platform",
                "schedules.status",
                "schedules.timezone");
        structural("일정 출처 곁 줄의 종류 enum·메신저 제공자 키(재설계 E)", "schedule_origins.kind", "schedule_origins.platform");
        structural("기념일 곁 줄의 며칠째 회차(숫자 목록, 재설계 E)", "schedule_anniversaries.milestone_days");
        structural("음력 곁 줄의 달력 이름 enum(KOREAN)", "schedule_lunar_dates.calendar");
        structural("음력 제안의 달력 이름 enum(KOREAN)", "interpretations.proposed_lunar_calendar");
        // 옮기기 전 모양(재설계 PR-D가 지운 칸) — 운영 사본 연습 ③은 옮기기 전 사본에서 돈다. 옮긴 뒤엔 칸이 없어 건너뛴다.
        structural(
                "옮기기 전 모임 일정 대상·성격과 근무표 멤버 빠진 까닭 enum",
                "roster_members.left_reason",
                "schedules.team_audience",
                "schedules.team_category_type");
        structural("공유 종류 색", "shared_category_colors.color");
        structural("연장 쪽·종료 질문 답 enum", "shift_overtimes.side", "shift_overtime_asks.answer");
        structural(
                "앱스토어 알림·구매의 종류·환경·결과 enum과 상품 id",
                "store_notifications.environment",
                "store_notifications.outcome",
                "store_notifications.subtype",
                "store_notifications.type",
                "store_purchases.entitlement",
                "store_purchases.environment",
                "store_purchases.product_id");
        structural(
                "모임·요청·투표의 상태·역할·대상·방식 enum과 시간대",
                "team_invite_denials.reason",
                "team_join_requests.status",
                "team_members.left_reason",
                "team_members.role",
                "team_schedule_invites.scope",
                "team_schedule_requests.kind",
                "team_schedule_requests.status",
                "team_schedules.kind",
                "team_time_poll_members.answer",
                "team_time_poll_members.joined_via",
                "team_time_polls.audience",
                "team_time_polls.category_type",
                "team_time_polls.close_reason",
                "team_time_polls.date_mode",
                "team_time_polls.status",
                "team_time_polls.timezone",
                "team_time_polls.unit",
                "teams.color",
                "teams.end_policy",
                "teams.join_policy",
                "teams.status",
                "teams.visibility");
        structural("동의 종류·약관 버전", "user_consents.policy_version", "user_consents.type");
        structural("회원 시간대", "users.timezone");
        structural("운영 상태판 추세 — 개수와 기다린 초만, 회원·글 없음", "ops_snapshots.gauges");
        structural(
                "워커 표 — 워커 이름(클래스.메서드)·종류·결과·연결 상태 enum, 실패 요약은 예외 클래스 이름 + 고정 글(메시지 안 실음)",
                "worker_runs.worker_name",
                "worker_runs.kind",
                "worker_runs.outcome",
                "worker_runs.error_summary",
                "worker_runs.connection_state",
                "worker_run_failures.worker_name",
                "worker_run_failures.error_summary");
        structural(
                "에이전트 턴 기록 — 에이전트 이름·앞문 까닭 낱말·채널·결과 enum·지시문 판 이름, 대화 글 없음",
                "agent_turns.channel",
                "agent_turns.routed_agent",
                "agent_turns.route_reason",
                "agent_turns.outcome",
                "agent_turns.prompt_version",
                "agent_tool_calls.agent_key",
                "agent_tool_calls.tool",
                "agent_tool_calls.outcome",
                "ai_usage_records.agent_key");
    }

    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "::1", "[::1]");

    private EncryptedColumnScrubber() {}

    private static void sealed(Rule rule, String... columns) {
        for (String column : columns) {
            put(column, new Plan(rule, null, null));
        }
    }

    private static void plain(String family, String format, String... columns) {
        for (String column : columns) {
            put(column, new Plan(Rule.PLAIN_TEXT, family, format));
        }
    }

    private static void structural(String reason, String... columns) {
        for (String column : columns) {
            put(column, new Plan(Rule.STRUCTURAL, null, null));
            STRUCTURAL.put(column, reason);
        }
    }

    private static void put(String column, Plan plan) {
        if (RULES.putIfAbsent(column, plan) != null) {
            throw new IllegalStateException("classified twice: " + column);
        }
    }

    /** {@code <jdbc-url> <user>} — 비밀번호는 묻지 않는다(로컬 컨테이너는 trust 인증). */
    public static void main(String[] args) throws SQLException {
        if (args.length < 2) {
            System.err.println("usage: EncryptedColumnScrubber <jdbc:postgresql://127.0.0.1:PORT/DB> <user>");
            System.exit(2);
        }
        requireLocal(args[0]);
        try (Connection connection = DriverManager.getConnection(args[0], args[1], "")) {
            Map<String, Long> changed = scrub(connection, ProdShapeWorld.testCipher());
            changed.forEach((column, rows) -> System.out.println(column + "\t" + rows));
            System.out.println("scrubbed " + changed.size() + " columns/tables (sealed ones with the TEST key)");
        }
    }

    static void requireLocal(String jdbcUrl) {
        if (!jdbcUrl.startsWith("jdbc:postgresql://")) {
            throw new IllegalArgumentException("not a postgres jdbc url");
        }
        String host = URI.create(jdbcUrl.substring("jdbc:".length())).getHost();
        if (host == null || !LOCAL_HOSTS.contains(host)) {
            throw new IllegalArgumentException("refusing to scrub a non-local database: " + host);
        }
    }

    /** 이 연결의 데이터베이스에 운영 사본 표식을 남긴다. 02-restore.sh와 같은 일(시험이 고정 데이터를 사본 삼을 때 쓴다). */
    public static void markAsRehearsalCopy(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("DO $$ BEGIN EXECUTE format('COMMENT ON DATABASE %I IS %L', current_database(), '"
                    + REHEARSAL_MARKER + "'); END $$");
        }
    }

    static void requireRehearsalMarker(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(
                        "SELECT shobj_description(oid, 'pg_database') FROM pg_database WHERE datname = current_database()")) {
            String marker = rows.next() ? rows.getString(1) : null;
            if (!REHEARSAL_MARKER.equals(marker)) {
                throw new IllegalStateException("refusing to scrub a database without the rehearsal marker"
                        + " (COMMENT ON DATABASE … IS '" + REHEARSAL_MARKER + "', left by 02-restore.sh)");
            }
        }
    }

    /** 칸 하나: 표·칸·종류·NULL 허용·최대 길이. */
    public record Column(String table, String name, String type, boolean nullable, Integer maxLength) {
        public String key() {
            return table + "." + name;
        }
    }

    /** 분류 안 된 칸(표.칸 (종류)). 비어 있어야 {@link #scrub}가 돈다. */
    public static List<String> unclassified(Connection connection) throws SQLException {
        List<String> unknown = new ArrayList<>();
        for (Column column : textualColumns(connection)) {
            if (!DROPPED_TABLES.contains(column.table()) && !RULES.containsKey(column.key())) {
                unknown.add(column.key() + " (" + column.type() + ")");
            }
        }
        return unknown;
    }

    /** 분류 수: 덮기·구조 값·지우는 표의 칸·지우는 표 — 보고와 시험이 쓴다. 이 스키마에 있는 칸만 센다. */
    public static Map<String, Integer> classificationCounts(Connection connection) throws SQLException {
        Map<String, Integer> counts = new TreeMap<>();
        Set<String> droppedPresent = new HashSet<>();
        for (Column column : textualColumns(connection)) {
            if (DROPPED_TABLES.contains(column.table())) {
                counts.merge("dropped-table columns", 1, Integer::sum);
                droppedPresent.add(column.table());
            } else if (RULES.containsKey(column.key())) {
                counts.merge(
                        RULES.get(column.key()).rule() == Rule.STRUCTURAL ? "structural" : "overwritten",
                        1,
                        Integer::sum);
            } else {
                counts.merge("unclassified", 1, Integer::sum);
            }
        }
        counts.put("dropped tables", droppedPresent.size());
        return counts;
    }

    /** 한 트랜잭션. 바꾼 칸(표.칸) → 줄 수, 지운 표 → 지운 줄 수. 표식·분류·지우기 안전이 하나라도 어긋나면 아무것도 바꾸지 않는다. */
    public static Map<String, Long> scrub(Connection connection, DataCipher cipher) throws SQLException {
        requireRehearsalMarker(connection);
        List<Column> columns = textualColumns(connection);
        List<String> unknown = unclassified(connection);
        if (!unknown.isEmpty()) {
            throw new IllegalStateException(
                    "columns without a scrub classification (add them to RULES, STRUCTURAL or DROPPED_TABLES): "
                            + unknown);
        }
        Map<String, List<Column>> byTable = new TreeMap<>();
        for (Column column : columns) {
            if (DROPPED_TABLES.contains(column.table())) {
                continue;
            }
            Plan plan = RULES.get(column.key());
            if (plan.rule() == Rule.STRUCTURAL) {
                continue;
            }
            if (!column.nullable() && (plan.rule() == Rule.PLAIN_NULL || plan.rule() == Rule.CLEAR)) {
                throw new IllegalStateException("cannot clear a NOT NULL column: " + column.key());
            }
            byTable.computeIfAbsent(column.table(), unused -> new ArrayList<>()).add(column);
        }
        Set<String> tables = tables(connection);
        requireDropsTouchNothingElse(connection);

        Map<String, Long> changed = new TreeMap<>();
        Map<String, Map<String, String>> fakes = new HashMap<>();
        boolean auto = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            for (String table : DROPPED_TABLES) {
                if (tables.contains(table)) {
                    try (Statement statement = connection.createStatement()) {
                        changed.put(table + " (rows deleted)", (long) statement.executeUpdate("DELETE FROM " + table));
                    }
                }
            }
            // 충돌 요약은 근무표 규칙의 원래 이름으로 차례를 찾으므로 규칙(ROSTER_NAMES)보다 먼저.
            if (RULES.containsKey("roster_solve_runs.conflict") && tables.contains("roster_solve_runs")) {
                changed.put("roster_solve_runs.conflict", solveConflictNames(connection));
            }
            for (Map.Entry<String, List<Column>> table : byTable.entrySet()) {
                changed.putAll(scrubTable(connection, table.getKey(), table.getValue(), cipher, fakes));
            }
            if (columns.stream().anyMatch(column -> column.key().equals("shift_types.rule_id"))) {
                changed.put("shift_types.name (roster rows)", rosterShiftTypeNames(connection));
            }
            connection.commit();
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(auto);
        }
        return changed;
    }

    /** 지우는 표를 남는 표가 CASCADE·SET NULL·SET DEFAULT로 가리키면 지우기가 남는 표를 바꾼다 — 멈춘다. NO ACTION이면 DB가 막는다. */
    private static void requireDropsTouchNothingElse(Connection connection) throws SQLException {
        List<String> touched = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(
                        """
                        SELECT conrelid::regclass::text, confrelid::regclass::text, confdeltype
                          FROM pg_constraint WHERE contype = 'f' AND confdeltype IN ('c', 'n', 'd')
                        """)) {
            while (rows.next()) {
                String from = rows.getString(1);
                String to = rows.getString(2);
                if (DROPPED_TABLES.contains(to) && !DROPPED_TABLES.contains(from)) {
                    touched.add(from + " → " + to + " (" + rows.getString(3) + ")");
                }
            }
        }
        if (!touched.isEmpty()) {
            throw new IllegalStateException("dropping these tables would change kept tables: " + touched);
        }
    }

    private static Map<String, Long> scrubTable(
            Connection connection,
            String table,
            List<Column> columns,
            DataCipher cipher,
            Map<String, Map<String, String>> fakes)
            throws SQLException {
        Map<String, Long> counts = new TreeMap<>();
        List<Column> rowWise = new ArrayList<>();
        for (Column column : columns) {
            Rule rule = RULES.get(column.key()).rule();
            if (rule == Rule.ROSTER_NAMES && table.equals("roster_positions")) {
                counts.put(column.key(), rosterPositionNames(connection, column.name()));
            } else if (rule == Rule.ROSTER_NAMES) {
                counts.put(column.key(), rosterNames(connection, table, column.name()));
            } else if (rule != Rule.SOLVE_CONFLICT_NAMES) {
                rowWise.add(column);
            }
        }
        if (rowWise.isEmpty()) {
            return counts;
        }
        // 줄마다 그 표의 칸을 한 번에 덮는다 — 칸마다 따로 고치면 ctid가 바뀌어 다음 칸이 줄을 잃는다. 평문은 원래 값을 읽어야 같은 가짜 값을 고른다.
        String select = "SELECT ctid::text AS row_id, "
                + String.join(
                        ", ",
                        rowWise.stream().map(EncryptedColumnScrubber::selectOf).toList())
                + " FROM " + table + " ORDER BY ctid";
        String update = "UPDATE " + table + " SET "
                + String.join(
                        ", ",
                        rowWise.stream()
                                .map(EncryptedColumnScrubber::assignmentOf)
                                .toList())
                + " WHERE ctid = ?::tid";
        long row = 0;
        int pending = 0;
        try (Statement statement = connection.createStatement();
                PreparedStatement write = connection.prepareStatement(update)) {
            // 큰 표를 한 번에 메모리로 읽지 않게(자동 커밋이 꺼진 트랜잭션 안이라 커서로 나눠 받는다).
            statement.setFetchSize(BATCH_ROWS);
            ResultSet rows = statement.executeQuery(select);
            while (rows.next()) {
                row++;
                for (int i = 0; i < rowWise.size(); i++) {
                    Column column = rowWise.get(i);
                    Object present = rows.getObject(i + 2);
                    if (present != null) {
                        counts.merge(column.key(), 1L, Long::sum);
                    }
                    bind(write, i + 1, column, present, row, cipher, fakes);
                }
                write.setString(rowWise.size() + 1, rows.getString("row_id"));
                write.addBatch();
                if (++pending == BATCH_ROWS) {
                    write.executeBatch();
                    pending = 0;
                }
            }
            if (pending > 0) {
                write.executeBatch();
            }
        }
        return counts;
    }

    /** 잠근 칸은 있는지만, 평문은 값을 읽는다. */
    private static String selectOf(Column column) {
        return RULES.get(column.key()).rule() == Rule.PLAIN_TEXT
                ? column.name()
                : "CASE WHEN " + column.name() + " IS NULL THEN NULL ELSE TRUE END AS " + column.name();
    }

    private static String assignmentOf(Column column) {
        return RULES.get(column.key()).rule() == Rule.JSON_EMPTY_OBJECT
                ? column.name() + " = CAST(? AS jsonb)"
                : column.name() + " = ?";
    }

    private static void bind(
            PreparedStatement write,
            int index,
            Column column,
            Object present,
            long row,
            DataCipher cipher,
            Map<String, Map<String, String>> fakes)
            throws SQLException {
        Plan plan = RULES.get(column.key());
        switch (plan.rule()) {
            case TEXT -> write.setBytes(
                    index, present == null ? null : cipher.seal(meaningOf(column.key()) + " " + row));
            case JSON_EMPTY_ARRAY -> write.setBytes(index, present == null ? null : cipher.seal("[]"));
            case CLEAR -> write.setBytes(index, null);
            case SECRET -> write.setBytes(index, present == null ? null : cipher.seal("scrubbed-" + row));
                // 형을 정하지 않은 NULL — text·jsonb 어느 칸에도 들어간다.
            case PLAIN_NULL -> write.setNull(index, Types.OTHER);
            case JSON_EMPTY_OBJECT -> write.setString(index, present == null ? null : "{}");
            case PLAIN_TEXT -> write.setString(
                    index, present == null ? null : fake(column, plan, present.toString(), fakes));
            default -> throw new IllegalStateException("not a row-wise rule: " + plan.rule());
        }
    }

    /** 묶음 안에서 같은 원래 값 → 같은 가짜 값. 방 id는 대소문자를 접는다(재설계가 LOWER로 맞춘다). */
    private static String fake(Column column, Plan plan, String original, Map<String, Map<String, String>> fakes) {
        Map<String, String> family = fakes.computeIfAbsent(plan.family(), unused -> new HashMap<>());
        String key = plan.family().equals("room") ? original.toLowerCase(Locale.ROOT) : original;
        String value =
                family.computeIfAbsent(key, unused -> String.format(Locale.ROOT, plan.format(), family.size() + 1));
        if (column.maxLength() != null && value.length() > column.maxLength()) {
            throw new IllegalStateException(
                    "fake value does not fit " + column.key() + " (" + column.maxLength() + "): " + value);
        }
        return value;
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 계산 충돌 요약의 근무 이름을 가짜 이름으로. 바꾼 줄 수. */
    private static long solveConflictNames(Connection connection) throws SQLException {
        List<String[]> updates = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(
                        """
                        SELECT s.ctid::text, s.conflict::text, %s
                          FROM roster_solve_runs s LEFT JOIN rosters r ON r.id = s.roster_id
                         WHERE s.conflict IS NOT NULL
                        """
                                .formatted(rulesShiftNames(connection)))) {
            while (rows.next()) {
                updates.add(new String[] {rows.getString(1), renameConflict(rows.getString(2), rows.getString(3))});
            }
        }
        try (PreparedStatement write = connection.prepareStatement(
                "UPDATE roster_solve_runs SET conflict = CAST(? AS jsonb) WHERE ctid = ?::tid")) {
            for (String[] update : updates) {
                write.setString(1, update[1]);
                write.setString(2, update[0]);
                write.addBatch();
            }
            write.executeBatch();
        }
        return updates.size();
    }

    private static final String CAPABLE_SUFFIX = " 가능한 멤버 ";

    static String renameConflict(String conflictJson, String rulesJson) {
        try {
            Map<String, String> names = new LinkedHashMap<>();
            if (rulesJson != null) {
                JsonNode shifts = JSON.readTree(rulesJson).path("shifts");
                for (int i = 0; i < shifts.size(); i++) {
                    String name = shifts.get(i).path("name").asText(null);
                    if (name != null) {
                        names.putIfAbsent(name, "근무 " + (i + 1));
                    }
                }
            }
            JsonNode conflict = JSON.readTree(conflictJson);
            // 규칙에 없는 이름(계산 뒤 규칙이 바뀜)도 "<이름> 가능한 멤버 N명" 줄에서 찾는다 — 요약 글의 이름은 이 줄들의 이름이다.
            int unknown = 0;
            for (JsonNode condition : conflict.path("conditions")) {
                String label = condition.path("label").asText("");
                int at = label.indexOf(CAPABLE_SUFFIX);
                if ("CAPABLE_MEMBERS".equals(condition.path("type").asText()) && at > 0) {
                    String name = label.substring(0, at);
                    if (!names.containsKey(name)) {
                        names.put(name, "옛 근무 " + (++unknown));
                    }
                    ((ObjectNode) condition).put("label", names.get(name) + label.substring(at));
                }
            }
            if (conflict.hasNonNull("summary") && conflict instanceof ObjectNode object) {
                String summary = conflict.get("summary").asText();
                // 긴 이름부터 — 한 이름이 다른 이름을 품어도 바르게 바뀌게.
                List<String> longestFirst = new ArrayList<>(names.keySet());
                longestFirst.sort((a, b) -> b.length() - a.length());
                for (String name : longestFirst) {
                    summary = summary.replace(name, names.get(name));
                }
                object.put("summary", summary);
            }
            return JSON.writeValueAsString(conflict);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("unreadable roster_solve_runs.conflict", e);
        }
    }

    /**
     * 충돌 요약의 이름 차례를 찾을 근무표 근무 이름 목록({@code {"shifts":[{"name":…}]}}). 옮기기 전 사본은 {@code rosters.rules}, 재설계 A 뒤는
     * {@code shift_types}(근무표 소속, 차례대로)에서.
     */
    private static String rulesShiftNames(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(
                        """
                        SELECT EXISTS (SELECT 1 FROM information_schema.columns
                                        WHERE table_schema = current_schema() AND table_name = 'rosters' AND column_name = 'rules')
                        """)) {
            rows.next();
            return rows.getBoolean(1)
                    ? "r.rules::text"
                    : "(SELECT jsonb_build_object('shifts', jsonb_agg(jsonb_build_object('name', t.name) ORDER BY t.sort_order))"
                            + " FROM shift_types t WHERE t.roster_id = r.id)::text";
        }
    }

    /** 근무표 시간대(재설계 A의 shift_types 근무표 줄) 이름 → 규칙 JSON 때와 같은 {@code 근무 N}(차례). */
    private static long rosterShiftTypeNames(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            return statement.executeUpdate(
                    "UPDATE shift_types SET name = '근무 ' || (sort_order + 1) WHERE roster_id IS NOT NULL");
        }
    }

    /** 근무표 포지션(재설계 A의 roster_positions) 이름·짧은 이름 → 규칙 JSON 때와 같은 {@code 포지션 N}·{@code PN}(차례). */
    private static long rosterPositionNames(Connection connection, String column) throws SQLException {
        String value = column.equals("short_name") ? "'P' || (sort_order + 1)" : "'포지션 ' || (sort_order + 1)";
        try (Statement statement = connection.createStatement()) {
            return statement.executeUpdate("UPDATE roster_positions SET " + column + " = " + value);
        }
    }

    /** 근무표 규칙 JSON의 근무·포지션 이름(과 짧은 이름)만 바꾼다. 차례 번호라 한 규칙 안에서 겹치지 않는다. id·시각·인원·조건은 그대로. */
    private static long rosterNames(Connection connection, String table, String column) throws SQLException {
        String renamed =
                """
                UPDATE %1$s SET %2$s = %2$s
                    || CASE WHEN jsonb_typeof(%2$s -> 'shifts') = 'array' THEN jsonb_build_object('shifts', COALESCE(
                           (SELECT jsonb_agg(CASE WHEN jsonb_typeof(e) = 'object' AND e ? 'name'
                                                  THEN e || jsonb_build_object('name', '근무 ' || o) ELSE e END ORDER BY o)
                              FROM jsonb_array_elements(%2$s -> 'shifts') WITH ORDINALITY AS x(e, o)), '[]'::jsonb))
                            ELSE '{}'::jsonb END
                    || CASE WHEN jsonb_typeof(%2$s -> 'positions') = 'array' THEN jsonb_build_object('positions', COALESCE(
                           (SELECT jsonb_agg(CASE WHEN jsonb_typeof(e) = 'object' AND e ? 'name'
                                                  THEN e || jsonb_build_object('name', '포지션 ' || o)
                                                       || CASE WHEN e ? 'shortName' THEN jsonb_build_object('shortName', 'P' || o)
                                                               ELSE '{}'::jsonb END
                                                  ELSE e END ORDER BY o)
                              FROM jsonb_array_elements(%2$s -> 'positions') WITH ORDINALITY AS x(e, o)), '[]'::jsonb))
                            ELSE '{}'::jsonb END
                 WHERE jsonb_typeof(%2$s) = 'object'
                """
                        .formatted(table, column);
        try (Statement statement = connection.createStatement()) {
            return statement.executeUpdate(renamed);
        }
    }

    /** 가짜 글의 앞말 — 칸 이름에서. 짧게 둬서 이름·제목 길이 제한 안에 든다. */
    private static String meaningOf(String column) {
        String name = column.substring(column.indexOf('.') + 1);
        if (name.contains("title")) {
            return "제목";
        }
        if (name.contains("location")) {
            return "장소";
        }
        if (name.startsWith("name") || name.equals("label_enc")) {
            return "이름";
        }
        if (name.contains("message")) {
            return "말";
        }
        return "메모";
    }

    private static Set<String> tables(Connection connection) throws SQLException {
        Set<String> tables = new HashSet<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT table_name FROM information_schema.tables"
                        + " WHERE table_schema = current_schema() AND table_type = 'BASE TABLE'")) {
            while (rows.next()) {
                tables.add(rows.getString(1));
            }
        }
        return tables;
    }

    /**
     * 글을 담을 수 있는 칸 전부(이름 차례): text·varchar·char·json·jsonb·bytea·글 배열·사용자 정의(vector 등). flyway 이력 표는 뺀다(마이그레이션
     * 이름·해시뿐).
     */
    public static List<Column> textualColumns(Connection connection) throws SQLException {
        List<Column> columns = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(
                        """
                        SELECT c.table_name, c.column_name, c.data_type, c.udt_name, c.is_nullable = 'YES', c.character_maximum_length
                          FROM information_schema.columns c
                          JOIN information_schema.tables t ON t.table_schema = c.table_schema AND t.table_name = c.table_name
                         WHERE c.table_schema = current_schema() AND t.table_type = 'BASE TABLE'
                           AND c.table_name <> 'flyway_schema_history'
                           AND (c.data_type IN ('text', 'character varying', 'character', 'json', 'jsonb', 'bytea', 'USER-DEFINED')
                                OR (c.data_type = 'ARRAY' AND c.udt_name IN ('_text', '_varchar', '_bpchar', '_json', '_jsonb')))
                         ORDER BY c.table_name, c.column_name
                        """)) {
            while (rows.next()) {
                String type = rows.getString(3);
                String udt = rows.getString(4);
                boolean nullable = rows.getBoolean(5);
                int length = rows.getInt(6);
                Integer maxLength = rows.wasNull() ? null : length;
                columns.add(new Column(
                        rows.getString(1),
                        rows.getString(2),
                        type.equals("USER-DEFINED") || type.equals("ARRAY") ? udt : type,
                        nullable,
                        maxLength));
            }
        }
        return columns;
    }
}
