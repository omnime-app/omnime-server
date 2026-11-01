package com.jaeychoi.omnime.infrastructure.persistence.moderation;

import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.moderation.report.UserEncounters;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 두 사람이 마주친 적이 있나 — 표 여럿을 EXISTS로 훑는 한 문장이다. 하나라도 걸리면 거기서 멈춘다. 신고 한 번에 한 번 불리므로 색인 경로만
 * 맞으면 된다(멤버·신청·일정 멤버·응답·조율 멤버 모두 사용자 쪽 색인이 있다).
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcUserEncounters implements UserEncounters {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public boolean met(UUID reporterId, UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                """
                SELECT EXISTS (SELECT 1 FROM team_members a JOIN team_members b ON b.team_id = a.team_id
                                 JOIN teams t ON t.id = a.team_id AND t.deleted_at IS NULL
                                WHERE a.user_id = :a AND b.user_id = :b AND a.left_at IS NULL AND b.left_at IS NULL)
                    OR EXISTS (SELECT 1 FROM team_join_requests r
                                 JOIN teams t ON t.id = r.team_id AND t.deleted_at IS NULL
                                 JOIN team_members m ON m.team_id = r.team_id AND m.role = 'OWNER' AND m.left_at IS NULL
                                WHERE (r.user_id = :a AND m.user_id = :b) OR (r.user_id = :b AND m.user_id = :a))
                    OR EXISTS (SELECT 1 FROM schedules s JOIN schedule_members m ON m.schedule_id = s.id
                                WHERE s.deleted_at IS NULL
                                  AND ((s.user_id = :a AND m.user_id = :b) OR (s.user_id = :b AND m.user_id = :a)))
                    OR EXISTS (SELECT 1 FROM schedule_members x JOIN schedule_members y ON y.schedule_id = x.schedule_id
                                WHERE x.user_id = :a AND y.user_id = :b)
                    OR EXISTS (SELECT 1 FROM schedules s JOIN team_schedule_requests r ON r.schedule_id = s.id
                                WHERE s.deleted_at IS NULL
                                  AND ((s.user_id = :a AND r.user_id = :b) OR (s.user_id = :b AND r.user_id = :a)))
                    OR EXISTS (SELECT 1 FROM team_time_poll_members x JOIN team_time_poll_members y ON y.poll_id = x.poll_id
                                 JOIN team_time_polls p ON p.id = x.poll_id
                                 JOIN teams t ON t.id = p.team_id AND t.deleted_at IS NULL
                                WHERE x.user_id = :a AND y.user_id = :b AND x.left_at IS NULL AND y.left_at IS NULL)
                    OR EXISTS (SELECT 1 FROM user_blocks
                                WHERE (blocker_id = :a AND blocked_id = :b) OR (blocker_id = :b AND blocked_id = :a))
                """,
                new MapSqlParameterSource("a", reporterId).addValue("b", userId),
                Boolean.class));
    }
}
