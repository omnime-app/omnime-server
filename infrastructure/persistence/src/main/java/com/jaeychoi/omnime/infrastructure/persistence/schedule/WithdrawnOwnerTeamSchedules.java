package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;

/**
 * 탈퇴 계정을 파기하기 전에 그 사람이 주인인 모임 일정을 남긴다(재설계 PR-D, 설계 6절) — 사용자 행을 지우면 일정이 CASCADE로 남의 참여 기록과 함께
 * 사라지던 길을 막는다. 사용자 파기({@code JdbcWithdrawnUserPurger})가 사용자 행을 지우기 직전, 같은 트랜잭션에서 부른다.
 *
 * <ul>
 *   <li>살아 있는 모임 일정에 참여자가 있으면 가장 먼저 참여한 사람에게 넘긴다 — 모임을 떠날 때의 자동 넘기기와 같은 규칙·같은 길
 *       ({@link JdbcTeamScheduleOwners#handOver}: 넘김 기록·알림·회차 예외를 함께 옮긴다).
 *   <li>넘길 사람이 없는 살아 있는 모임 일정은 지움 표시({@code TEAM} — 모임을 떠나며 넘길 사람이 없어 지운 것과 같다).
 *   <li>그래도 그 사람이 주인인 모임 일정(지운 것)은 주인 칸을 비운다 — 지운 일정만 주인이 비어 있을 수 있다({@code ck_schedules_owner}).
 * </ul>
 *
 * <p>개인 일정과 그 사람의 근무표 근무(성격 SHIFT — 그 사람 한 사람의 일정이고 게시본 칸도 사용자와 함께 지워진다)는 지금처럼 사용자 행과 함께
 * 지워진다(그 사람의 기록이다).
 */
public final class WithdrawnOwnerTeamSchedules {

    private WithdrawnOwnerTeamSchedules() {}

    /** @return 남긴 모임 일정 수(넘김 + 지움 표시 + 주인 비움) */
    public static int release(NamedParameterJdbcTemplate jdbc, UUID userId, Instant at) {
        MapSqlParameterSource params = new MapSqlParameterSource("userId", userId);
        List<UUID> unclaimed = new ArrayList<>();
        int handedOver = 0;
        List<Object[]> live = jdbc.query(
                """
                SELECT s.id,
                       (SELECT m.user_id FROM schedule_members m
                         WHERE m.schedule_id = s.id AND m.user_id <> :userId
                         ORDER BY m.joined_at, m.user_id LIMIT 1) AS heir
                  FROM schedules s JOIN team_schedules ts ON ts.schedule_id = s.id
                 WHERE s.user_id = :userId AND s.deleted_at IS NULL AND ts.kind <> 'SHIFT'
                 ORDER BY s.id
                   FOR UPDATE OF s
                """,
                params,
                (rs, i) -> new Object[] {rs.getObject("id", UUID.class), rs.getObject("heir", UUID.class)});
        JdbcTeamScheduleOwners owners = new JdbcTeamScheduleOwners(jdbc);
        for (Object[] row : live) {
            UUID scheduleId = (UUID) row[0];
            UUID heir = (UUID) row[1];
            if (heir == null) {
                unclaimed.add(scheduleId);
            } else {
                owners.handOver(scheduleId, userId, heir, at);
                handedOver++;
            }
        }
        if (!unclaimed.isEmpty()) {
            new ScheduleDeletionSql(jdbc)
                    .softDelete(userId, unclaimed, ScheduleDeletion.by(null, ScheduleDeletedVia.TEAM));
        }
        int cleared = jdbc.update(
                """
                UPDATE schedules SET user_id = NULL
                 WHERE user_id = :userId AND deleted_at IS NOT NULL
                   AND EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = schedules.id AND ts.kind <> 'SHIFT')
                """,
                params);
        return handedOver + cleared;
    }
}
