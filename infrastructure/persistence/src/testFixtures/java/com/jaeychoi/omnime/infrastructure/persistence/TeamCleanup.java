package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 시험이 만든 모임을 뒷정리로 진짜 지운다. 운영에서는 모임을 지우지 않고(지움 표시, 재설계 PR-D) 모임을 가리키는 외래 키가 RESTRICT라 {@code DELETE
 * FROM teams}만으로는 지워지지 않는다 — 전에 CASCADE가 하던 일을 시험 뒷정리에서만 차례대로 한다. 모임 일정 행은 남긴다(전에도 모임만 사라지고 일정은
 * 남았다) — 모임 곁 줄만 지운다.
 */
public final class TeamCleanup {

    private TeamCleanup() {}

    /** {@code SELECT id FROM teams WHERE <where>}로 고른 모임을 지운다. */
    public static int delete(JdbcTemplate jdbc, String where, Object... args) {
        List<UUID> teams = jdbc.queryForList("SELECT id FROM teams WHERE " + where, UUID.class, args);
        for (UUID team : teams) {
            jdbc.update(
                    """
                    DELETE FROM schedule_shifts f USING shift_types st JOIN rosters r ON r.id = st.roster_id
                     WHERE st.id = f.shift_type_id AND r.team_id = ?
                    """,
                    team);
            jdbc.update("DELETE FROM rosters WHERE team_id = ?", team);
            jdbc.update("DELETE FROM roster_templates WHERE team_id = ?", team);
            jdbc.update("DELETE FROM team_time_polls WHERE team_id = ?", team);
            jdbc.update("DELETE FROM team_schedules WHERE team_id = ?", team);
            jdbc.update("DELETE FROM interpretation_jobs WHERE team_id = ?", team);
            jdbc.update("DELETE FROM interpretations WHERE team_id = ? OR asked_team_id = ?", team, team);
            jdbc.update("DELETE FROM team_invite_history WHERE team_id = ?", team);
            jdbc.update("DELETE FROM team_invites WHERE team_id = ?", team);
            jdbc.update("DELETE FROM team_join_requests WHERE team_id = ?", team);
            jdbc.update("DELETE FROM team_invite_denials WHERE team_id = ?", team);
            jdbc.update("DELETE FROM team_members WHERE team_id = ?", team);
            jdbc.update("DELETE FROM teams WHERE id = ?", team);
        }
        return teams.size();
    }
}
