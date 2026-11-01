package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.team.handover.TeamScheduleOwners;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 모임 일정의 주인 넘기기. SQL로 한다 — 일정 행의 {@code @Version}을 올리지 않는다(멤버 줄·잠금과 같다: 주인이 바뀌었다고 고치는 중인
 * 사람이 충돌하면 안 된다). 부르는 쪽이 일정 행을 잠근 트랜잭션 안이다.
 *
 * <p>함께 옮기는 것: 새 주인의 멤버 알림 → 주인 알림({@code schedule_reminders}), 회차 예외의 주인 칸. 새 주인의 체크 기간은 멤버
 * 줄을 지울 때처럼 닫는다(주인은 기간 없이 센다). 외부 캘린더 짝은 넘긴 사람의 기기 것이라 비운다 — 새 주인의 짝 고유 색인에 걸리지 않게도.
 *
 * <p>근무의 연장 기록({@code shift_overtimes})과 근무 종료 알림 상태({@code shift_overtime_asks})는 옮기지 않고 지운다 — 넘긴 사람이 남긴
 * 개인 기록이라 새 주인의 것이 아니다(#533 설계 메모 3-c). 근무(근무표가 만든 일정)는 참여자가 없어 지금은 넘기기에 닿지 않지만, 주인이 바뀌는
 * 유일한 길이라 여기서 막는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcTeamScheduleOwners implements TeamScheduleOwners {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public void handOver(UUID scheduleId, UUID from, UUID to, Instant at) {
        MapSqlParameterSource params = new MapSqlParameterSource("scheduleId", scheduleId)
                .addValue("from", from)
                .addValue("to", to)
                .addValue("at", at.atOffset(ZoneOffset.UTC));
        List<Integer> reminders = jdbc.queryForList(
                """
                SELECT minutes_before FROM schedule_member_reminders
                 WHERE schedule_id = :scheduleId AND user_id = :to
                 ORDER BY minutes_before
                """,
                params,
                Integer.class);
        // 넘기는 사람의 기기 짝은 받는 사람의 것이 아니다. 주인을 바꾸기 전에 푼다. 출처(CALENDAR)는 그대로 남는다.
        jdbc.update(
                """
                DELETE FROM calendar_event_links l USING calendar_connections c
                 WHERE l.connection_id = c.id AND c.reader = 'DEVICE' AND l.schedule_id = :scheduleId
                   AND EXISTS (SELECT 1 FROM schedules s WHERE s.id = :scheduleId AND s.user_id = :from AND s.deleted_at IS NULL)
                """,
                params);
        int moved = jdbc.update(
                """
                UPDATE schedules
                   SET user_id = :to
                 WHERE id = :scheduleId AND user_id = :from AND deleted_at IS NULL
                   AND EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = schedules.id)
                """,
                params);
        if (moved == 0) {
            throw new IllegalStateException(
                    "schedule " + scheduleId + " is not a team schedule owned by the one handing it over");
        }
        // 넘긴 때는 수정 기록의 HANDED_OVER 한 줄이다(재설계 PR-D) — 고친 사람은 넘겨받은 주인, 바뀐 칸은 없다. 앱 목록·Omni 도구에는 보이지 않는다.
        jdbc.update(
                """
                INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at)
                VALUES (:id, :scheduleId, :to, 'HANDED_OVER', NULL, :at)
                """,
                params.addValue("id", UuidV7.generate(at)));
        CheckPeriodsSql.close(jdbc, scheduleId, to);
        jdbc.update("DELETE FROM schedule_members WHERE schedule_id = :scheduleId AND user_id = :to", params);
        jdbc.update("DELETE FROM schedule_reminders WHERE schedule_id = :scheduleId", params);
        for (Integer minutes : reminders) {
            jdbc.update(
                    """
                    INSERT INTO schedule_reminders (id, schedule_id, minutes_before)
                    VALUES (:id, :scheduleId, :minutes)
                    """,
                    new MapSqlParameterSource("id", UuidV7.generate())
                            .addValue("scheduleId", scheduleId)
                            .addValue("minutes", minutes));
        }
        jdbc.update("UPDATE schedule_occurrence_overrides SET user_id = :to WHERE schedule_id = :scheduleId", params);
        jdbc.update("DELETE FROM shift_overtimes WHERE schedule_id = :scheduleId", params);
        jdbc.update("DELETE FROM shift_overtime_asks WHERE schedule_id = :scheduleId", params);
    }
}
