package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 연동이 붙을 모임 행. 받는 연동 조건이 teams와 조인하므로(진행 중인 모임만) 받는 질의를 보는 시험은 모임 행이 있어야 한다. 이름은
 * 잠근 글이라 아무 바이트나 넣는다 — 연동 쪽은 모임 이름을 읽지 않는다.
 */
final class TeamRows {

    private TeamRows() {}

    static UUID put(JdbcTemplate jdbc, UUID teamId, String status) {
        boolean pending = "PENDING_DELETE".equals(status);
        boolean archived = "ARCHIVED".equals(status);
        jdbc.update(
                """
                INSERT INTO teams (id, name_enc, color, status, archived_at, delete_requested_at, purge_at,
                                   created_at, updated_at)
                VALUES (?, decode('00', 'hex'), '#FF8A00', ?, CASE WHEN ? THEN NOW() END, CASE WHEN ? THEN NOW() END,
                        CASE WHEN ? THEN NOW() + INTERVAL '7 days' END, NOW(), NOW())
                ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status, archived_at = EXCLUDED.archived_at,
                    delete_requested_at = EXCLUDED.delete_requested_at, purge_at = EXCLUDED.purge_at
                """,
                teamId,
                status,
                archived,
                pending,
                pending);
        return teamId;
    }

    static UUID active(JdbcTemplate jdbc, UUID teamId) {
        return put(jdbc, teamId, "ACTIVE");
    }
}
