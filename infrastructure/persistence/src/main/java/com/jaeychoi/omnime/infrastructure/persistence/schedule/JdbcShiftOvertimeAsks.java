package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftEnded;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAnswer;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAsks;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 근무 종료 알림의 상태({@code shift_overtime_asks}, V20261031_2142). 끝난 근무 찾기는 부분 색인 {@code idx_schedules_shift_end}(살아 있는
 * 근무의 끝 시각)를 탄다.
 *
 * <p>"근무가 끝나기 전에 남긴 연장"(예정)과 "끝난 뒤에 남긴 연장"(기록)은 연장 줄의 {@code updated_at}과 근무 끝 시각으로 가른다 — 예정을
 * 끝난 뒤에 고치면 기록이 된다. 끝난 근무인지는 근무를 마지막으로 만들거나 고친 때({@code schedules.updated_at})가 근무 끝보다 앞서야 한다 —
 * 지난날로 옮겼거나 지난 근무를 나중에 적은 것을 "방금 끝났다"로 묻지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcShiftOvertimeAsks implements ShiftOvertimeAsks {

    /** 연장 예정은 최대 12시간이라 근무 끝이 이만큼 앞선 줄까지 색인으로 훑고, 실제 끝으로 다시 거른다. */
    private static final String ENDED =
            """
            SELECT s.id, s.user_id, s.shift_name, s.roster_id, o.minutes, o.side, o.note_enc
              FROM schedules s
              LEFT JOIN shift_overtimes o
                ON o.schedule_id = s.id AND o.user_id = s.user_id
             WHERE s.deleted_at IS NULL
               AND (s.shift_code IS NOT NULL OR s.roster_id IS NOT NULL)
               AND s.end_at > CAST(:since AS TIMESTAMPTZ) - INTERVAL '12 hours'
               AND s.end_at <= :now
               AND s.all_day = FALSE
               AND s.team_hidden_at IS NULL
               AND (s.team_id IS NULL OR NOT EXISTS (
                        SELECT 1 FROM teams t WHERE t.id = s.team_id AND t.moderated_hidden_at IS NOT NULL))
               AND s.updated_at < s.end_at
               AND (o.schedule_id IS NULL OR o.updated_at < s.end_at)
               AND s.end_at + CASE WHEN o.side = 'AFTER' THEN make_interval(mins => o.minutes) ELSE INTERVAL '0' END
                   > :since
               AND s.end_at + CASE WHEN o.side = 'AFTER' THEN make_interval(mins => o.minutes) ELSE INTERVAL '0' END
                   <= :now
               AND NOT EXISTS (
                        SELECT 1 FROM shift_overtime_asks a WHERE a.schedule_id = s.id AND a.user_id = s.user_id)
               AND (CAST(:after AS UUID) IS NULL OR s.id > CAST(:after AS UUID))
             ORDER BY s.id
             LIMIT :limit
            """;

    /** 넣는 순간에 다시 본다 — 찾은 뒤 그사이 근무를 지웠거나 끝난 뒤 연장을 남겼으면 넣지 않는다. */
    private static final String CLAIM =
            """
            INSERT INTO shift_overtime_asks (schedule_id, user_id, asked_at)
            SELECT s.id, s.user_id, :at
              FROM schedules s
             WHERE s.id = :scheduleId AND s.user_id = :userId AND s.deleted_at IS NULL
               AND NOT EXISTS (
                        SELECT 1 FROM shift_overtimes o
                         WHERE o.schedule_id = s.id AND o.user_id = s.user_id AND o.updated_at >= s.end_at)
            ON CONFLICT (schedule_id, user_id) DO NOTHING
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final DataCipher cipher;

    @Override
    public List<ShiftEnded> endedBetween(Instant since, Instant now, UUID after, int limit) {
        return jdbc.query(
                ENDED,
                new MapSqlParameterSource("since", since.atOffset(ZoneOffset.UTC))
                        .addValue("now", now.atOffset(ZoneOffset.UTC))
                        .addValue("after", after)
                        .addValue("limit", limit),
                (rs, rowNum) -> {
                    int minutes = rs.getInt("minutes");
                    boolean planned = !rs.wasNull();
                    byte[] note = rs.getBytes("note_enc");
                    return new ShiftEnded(
                            rs.getObject("id", UUID.class),
                            rs.getObject("user_id", UUID.class),
                            rs.getString("shift_name"),
                            rs.getObject("roster_id", UUID.class) != null,
                            planned
                                    ? new ShiftOvertime(
                                            minutes,
                                            ShiftOvertime.Side.valueOf(rs.getString("side")),
                                            note == null ? null : cipher.open(note))
                                    : null);
                });
    }

    @Override
    public boolean claim(UUID scheduleId, UUID userId, Instant at) {
        return jdbc.update(
                        CLAIM,
                        new MapSqlParameterSource("scheduleId", scheduleId)
                                .addValue("userId", userId)
                                .addValue("at", at.atOffset(ZoneOffset.UTC)))
                > 0;
    }

    @Override
    public void answer(UUID scheduleId, UUID userId, ShiftOvertimeAnswer answer, Instant at) {
        jdbc.update(
                """
                INSERT INTO shift_overtime_asks (schedule_id, user_id, answer, answered_at)
                VALUES (:scheduleId, :userId, :answer, :at)
                ON CONFLICT (schedule_id, user_id) DO UPDATE
                   SET answer = EXCLUDED.answer, answered_at = EXCLUDED.answered_at
                """,
                new MapSqlParameterSource("scheduleId", scheduleId)
                        .addValue("userId", userId)
                        .addValue("answer", answer.name())
                        .addValue("at", at.atOffset(ZoneOffset.UTC)));
    }
}
