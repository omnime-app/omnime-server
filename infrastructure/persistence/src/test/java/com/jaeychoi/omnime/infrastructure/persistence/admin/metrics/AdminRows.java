package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 새 어드민 질의 시험의 행 넣기. 테스트가 신경 쓰는 칸만 받고 나머지는 스키마가 받는 최소값으로 채운다. 봉인 칸은 아무 바이트나
 * 넣는다 — 질의는 글을 읽지 않는다.
 */
record AdminRows(JdbcTemplate jdbc) {

    void clear() {
        for (String table : new String[] {
            "ai_usage_records",
            "interpretation_job_messages",
            "interpretation_jobs",
            "interpretations",
            "schedules",
            "analytics_events",
            "user_daily_activity",
            "automation_settings",
            "users"
        }) {
            jdbc.update("DELETE FROM " + table);
        }
    }

    UUID user(Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, nickname, timezone, created_at) VALUES (?, ?, 'Asia/Seoul', ?)",
                id,
                "지표-" + id,
                Timestamp.from(createdAt));
        return id;
    }

    void markTest(UUID userId) {
        jdbc.update("UPDATE users SET is_test = TRUE WHERE id = ?", userId);
    }

    void event(UUID userId, String name, Instant occurredAt, String props) {
        jdbc.update(
                """
                INSERT INTO analytics_events (id, client_event_id, user_id, name, occurred_at, props)
                VALUES (?, ?, ?, ?, ?, ?::jsonb)
                """,
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId,
                name,
                Timestamp.from(occurredAt),
                props);
    }

    /** 세션과 받은 시각까지 정한 앱 이벤트. 받은 시각을 주지 않으면 지금이다. */
    void event(UUID userId, String name, Instant occurredAt, String props, UUID sessionId, Instant receivedAt) {
        jdbc.update(
                """
                INSERT INTO analytics_events
                    (id, client_event_id, user_id, name, occurred_at, props, session_id, received_at)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, COALESCE(?, NOW()))
                """,
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId,
                name,
                Timestamp.from(occurredAt),
                props,
                sessionId,
                receivedAt == null ? null : Timestamp.from(receivedAt));
    }

    void notifications(UUID userId, boolean pushEnabled, boolean marketingPushEnabled) {
        jdbc.update(
                "INSERT INTO notification_settings (user_id, push_enabled, marketing_push_enabled) VALUES (?, ?, ?)",
                userId,
                pushEnabled,
                marketingPushEnabled);
    }

    void inquiry(UUID userId, String category, Instant createdAt) {
        jdbc.update(
                """
                INSERT INTO inquiries (id, user_id, category, title, content, created_at)
                VALUES (?, ?, ?, '제목', '내용', ?)
                """,
                UUID.randomUUID(),
                userId,
                category,
                Timestamp.from(createdAt));
    }

    /** 해석 요청 하나. {@code proposal}이 있으면 잡이 그 제안을 가리킨다(묶음의 첫 제안). */
    UUID job(UUID userId, String inputSource, String status, Instant createdAt, UUID proposal) {
        return job(userId, inputSource, status, createdAt, proposal, null, null);
    }

    UUID job(
            UUID userId,
            String inputSource,
            String status,
            Instant createdAt,
            UUID proposal,
            UUID retriedFrom,
            String purpose) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO interpretation_jobs
                    (id, user_id, input_source, status, created_at, interpretation_id, retried_from_job_id, purpose)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                userId,
                inputSource,
                status,
                Timestamp.from(createdAt),
                proposal,
                retriedFrom,
                purpose);
        return id;
    }

    void memoMessage(UUID jobId, UUID userId, Instant sentAt) {
        jdbc.update(
                """
                INSERT INTO interpretation_job_messages (id, job_id, user_id, seq, memos_enc, sent_at)
                VALUES (?, ?, ?, 0, '\\x01'::bytea, ?)
                """,
                UUID.randomUUID(),
                jobId,
                userId,
                Timestamp.from(sentAt));
    }

    /** 제안 하나. 대기가 아니면 만든 때에 정해진 것으로 넣는다(트리거는 비어 있을 때만 지금으로 찍는다). */
    UUID proposal(UUID userId, String type, String status, String reviewReason, UUID groupId, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO interpretations
                    (id, user_id, confidence, type, status, review_reason, group_id, created_at, resolved_at)
                VALUES (?, ?, 0.9, ?, ?, ?, ?, ?, ?)
                """,
                id,
                userId,
                type,
                status,
                reviewReason,
                groupId,
                Timestamp.from(createdAt),
                status.equals("PENDING") ? null : Timestamp.from(createdAt));
        return id;
    }

    void acceptEdited(UUID proposalId) {
        jdbc.update("UPDATE interpretations SET status = 'ACCEPTED', accepted_edited = TRUE WHERE id = ?", proposalId);
    }

    void resolvedAt(UUID proposalId, Instant at) {
        jdbc.update("UPDATE interpretations SET resolved_at = ? WHERE id = ?", Timestamp.from(at), proposalId);
    }

    void schedule(UUID userId, String source, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, created_at)
                VALUES (?, ?, '\\x01'::bytea, ?, 'Asia/Seoul', ?)
                """,
                id,
                userId,
                Timestamp.from(createdAt),
                Timestamp.from(createdAt));
        // 출처는 곁 줄이다(재설계 PR-E) — 손으로 만든 일정은 줄이 없다.
        if (!"MANUAL".equals(source)) {
            jdbc.update(
                    "INSERT INTO schedule_origins (schedule_id, kind) VALUES (?, ?)",
                    id,
                    "CALENDAR".equals(source) ? "CALENDAR_DEVICE" : source);
        }
    }

    void usage(UUID userId, String prompt, String model, BigDecimal costUsd, boolean automatic, Instant calledAt) {
        jdbc.update(
                """
                INSERT INTO ai_usage_records
                    (id, user_id, prompt, model, input_tokens, output_tokens, cached_input_tokens, reasoning_tokens,
                     cost_usd, called_at, automatic)
                VALUES (?, ?, ?, ?, 0, 0, 0, 0, ?, ?, ?)
                """,
                UUID.randomUUID(),
                userId,
                prompt,
                model,
                costUsd,
                Timestamp.from(calledAt),
                automatic);
    }

    void automation(UUID userId, String mode, Instant updatedAt) {
        jdbc.update(
                """
                INSERT INTO automation_settings (user_id, default_mode, minimum_confidence, updated_at)
                VALUES (?, ?, 0.8, ?)
                """,
                userId,
                mode,
                Timestamp.from(updatedAt));
    }
}
