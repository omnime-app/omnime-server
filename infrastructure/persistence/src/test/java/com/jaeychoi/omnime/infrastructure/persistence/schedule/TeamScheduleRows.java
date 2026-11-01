package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 시험이 일정을 모임 일정으로 만드는 줄(재설계 PR-D — 모임 칸은 {@code team_schedules}·{@code team_schedule_invites} 곁 줄이다). 숨김은 일정마다가
 * 아니라 모임 상태라, 일정 하나를 숨기려면 운영자가 숨긴 모임으로 옮긴다({@link #hiddenTeam}).
 */
final class TeamScheduleRows {

    private TeamScheduleRows() {}

    /** 성격 PLAIN·참여자 편집 켬(옛 시험의 기본). */
    static void attach(JdbcTemplate jdbc, UUID scheduleId, UUID teamId, String audience, boolean applyOpen) {
        attach(jdbc, scheduleId, teamId, audience, applyOpen, "PLAIN", true);
    }

    static void attach(
            JdbcTemplate jdbc,
            UUID scheduleId,
            UUID teamId,
            String audience,
            boolean applyOpen,
            String kind,
            boolean participantsCanEdit) {
        jdbc.update(
                """
                INSERT INTO team_schedules (schedule_id, team_id, kind, participants_can_edit) VALUES (?, ?, ?, ?)
                ON CONFLICT (schedule_id) DO UPDATE SET team_id = EXCLUDED.team_id, kind = EXCLUDED.kind,
                    participants_can_edit = EXCLUDED.participants_can_edit
                """,
                scheduleId,
                teamId,
                kind,
                participantsCanEdit);
        if ("SHIFT".equals(kind)) {
            jdbc.update("DELETE FROM team_schedule_invites WHERE schedule_id = ?", scheduleId);
            return;
        }
        String scope = "ALL".equals(audience) ? "ALL" : applyOpen ? "SELECTED_OPEN" : "SELECTED_CLOSED";
        jdbc.update(
                """
                INSERT INTO team_schedule_invites (schedule_id, scope) VALUES (?, ?)
                ON CONFLICT (schedule_id) DO UPDATE SET scope = EXCLUDED.scope
                """,
                scheduleId,
                scope);
    }

    /** 모임 일정이 아닌 일정으로. */
    static void detach(JdbcTemplate jdbc, UUID scheduleId) {
        jdbc.update("DELETE FROM team_schedules WHERE schedule_id = ?", scheduleId);
    }

    /** 운영자가 숨긴 모임 하나를 만든다 — 그 모임의 일정은 모두에게서 숨는다. */
    static UUID hiddenTeam(JdbcTemplate jdbc) {
        UUID team = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at, moderated_hidden_at)"
                        + " VALUES (?, ?, '#6366F2', now(), now(), now())",
                team,
                new byte[] {1});
        return team;
    }

    /** 이 일정들을 그 모임으로 옮긴다(누구에게 줄은 그대로). */
    static void moveTo(JdbcTemplate jdbc, UUID teamId, UUID... scheduleIds) {
        for (UUID id : scheduleIds) {
            jdbc.update("UPDATE team_schedules SET team_id = ? WHERE schedule_id = ?", teamId, id);
        }
    }

    /** 숨김을 푼다. */
    static void unhide(JdbcTemplate jdbc, UUID teamId) {
        jdbc.update("UPDATE teams SET moderated_hidden_at = NULL WHERE id = ?", teamId);
    }

    /** 주인이 넘어간 때 — 수정 기록의 HANDED_OVER 한 줄(고친 사람 = 지금 주인). */
    static void handedOver(JdbcTemplate jdbc, UUID scheduleId, Instant at) {
        jdbc.update(
                """
                INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at)
                SELECT gen_random_uuid(), id, user_id, 'HANDED_OVER', NULL, ? FROM schedules WHERE id = ?
                """,
                Timestamp.from(at),
                scheduleId);
    }
}
