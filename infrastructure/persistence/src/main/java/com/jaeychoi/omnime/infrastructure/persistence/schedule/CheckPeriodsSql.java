package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 함께하는 사람이 체크할 수 있던 기간({@code schedule_member_periods}). 멤버 행을 바꾸는 모든 곳이 <b>같은 트랜잭션에서</b>
 * 부른다 — 들어오기·권한 바꾸기·나가기·빼기·공유 멈추기·탈퇴. 한 곳이라도 빠지면 그 사람이 지난 회차를 셀 때 사라지거나 끝없이
 * 남는다. 시각은 DB 시계다(멤버 행과 같은 트랜잭션의 지금).
 */
final class CheckPeriodsSql {

    private CheckPeriodsSql() {}

    /** 체크할 수 있는 자리면 연다. 이미 열려 있으면 그대로다. */
    static void openIfChecking(NamedParameterJdbcTemplate jdbc, UUID scheduleId, UUID userId, ScheduleRole role) {
        if (!role.canCheck() || role.isOwner()) {
            return;
        }
        jdbc.update(
                """
                INSERT INTO schedule_member_periods (schedule_id, user_id, started_at)
                VALUES (:scheduleId, :userId, now())
                ON CONFLICT DO NOTHING
                """,
                member(scheduleId, userId));
    }

    static void close(NamedParameterJdbcTemplate jdbc, UUID scheduleId, UUID userId) {
        jdbc.update(
                """
                UPDATE schedule_member_periods SET ended_at = now()
                 WHERE schedule_id = :scheduleId AND user_id = :userId AND ended_at IS NULL
                """,
                member(scheduleId, userId));
    }

    /** 권한이 바뀌었다 — 체크할 수 있는 자리면 열고, 보기만 가능이면 닫는다. */
    static void follow(NamedParameterJdbcTemplate jdbc, UUID scheduleId, UUID userId, ScheduleRole role) {
        if (role.canCheck()) {
            openIfChecking(jdbc, scheduleId, userId, role);
        } else {
            close(jdbc, scheduleId, userId);
        }
    }

    static void closeAllIn(NamedParameterJdbcTemplate jdbc, UUID scheduleId) {
        jdbc.update(
                "UPDATE schedule_member_periods SET ended_at = now() WHERE schedule_id = :scheduleId AND ended_at IS NULL",
                new MapSqlParameterSource("scheduleId", scheduleId));
    }

    /** 탈퇴 — 그 사람의 기간과, 그 사람이 공유한 일정(지운 일정까지)에 함께하던 사람들의 기간을 닫는다. */
    static void closeAllOf(NamedParameterJdbcTemplate jdbc, UUID userId) {
        jdbc.update(
                """
                UPDATE schedule_member_periods SET ended_at = now()
                 WHERE ended_at IS NULL
                   AND (user_id = :userId
                        OR schedule_id IN (SELECT id FROM schedules WHERE user_id = :userId))
                """,
                new MapSqlParameterSource("userId", userId));
    }

    private static MapSqlParameterSource member(UUID scheduleId, UUID userId) {
        return new MapSqlParameterSource("scheduleId", scheduleId).addValue("userId", userId);
    }
}
