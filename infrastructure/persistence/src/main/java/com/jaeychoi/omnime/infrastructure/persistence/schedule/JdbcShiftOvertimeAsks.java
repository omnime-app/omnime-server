package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftEnded;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAnswer;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAsks;
import com.jaeychoi.omnime.infrastructure.persistence.shift.ShiftTypeValues;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 근무 종료 알림의 상태({@code shift_overtime_asks}, V20261031_2142). 열쇠는 근무 일정 하나다(재설계 PR-C — 묻는 사람은 늘 일정 주인). 끝난 근무
 * 찾기는 부분 색인 {@code idx_schedules_live_end}(살아 있는 일정의 끝 시각)로 구간을 좁히고 근무 곁 줄({@code schedule_shifts})이 있는 일정만 남긴다
 * — "근무인가"는 그 줄 하나다. 종류의 성격을 근무에서 바꾸거나 종류를 지우면 근무 줄이 지워져 묻지 않는다. 근무 이름은 ShiftTypeValues 한 곳에서.
 *
 * <p>"근무가 끝나기 전에 남긴 연장"(예정)과 "끝난 뒤에 남긴 연장"(기록)은 연장 줄의 {@code updated_at}과 근무 끝 시각으로 가른다 — 예정을
 * 끝난 뒤에 고치면 기록이 된다. 끝난 근무인지는 근무를 마지막으로 만들거나 고친 때({@code schedules.updated_at})가 근무 끝보다 앞서야 한다 —
 * 지난날로 옮겼거나 지난 근무를 나중에 적은 것을 "방금 끝났다"로 묻지 않는다.
 */
final class JdbcShiftOvertimeAsks implements ShiftOvertimeAsks {

    /** 연장 예정은 최대 12시간이라 근무 끝이 이만큼 앞선 줄까지 색인으로 훑고, 실제 끝으로 다시 거른다. */
    private static final String ENDED =
            """
            SELECT s.id, s.user_id, f.shift_type_id, f.shift_type_revision, st.revision AS current_revision,
                   st.roster_id, o.minutes, o.side, o.note_enc
              FROM schedules s
              JOIN schedule_shifts f ON f.schedule_id = s.id
              JOIN shift_types st ON st.id = f.shift_type_id
              LEFT JOIN shift_overtimes o ON o.schedule_id = s.id
             WHERE s.deleted_at IS NULL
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
               AND NOT EXISTS (SELECT 1 FROM shift_overtime_asks a WHERE a.schedule_id = s.id)
               AND (CAST(:after AS UUID) IS NULL OR s.id > CAST(:after AS UUID))
             ORDER BY s.id
             LIMIT :limit
            """;

    /** 넣는 순간에 다시 본다 — 찾은 뒤 그사이 근무를 지웠거나 끝난 뒤 연장을 남겼으면 넣지 않는다. */
    private static final String CLAIM =
            """
            INSERT INTO shift_overtime_asks (schedule_id, asked_at)
            SELECT s.id, :at
              FROM schedules s
             WHERE s.id = :scheduleId AND s.user_id = :userId AND s.deleted_at IS NULL
               AND EXISTS (SELECT 1 FROM schedule_shifts f WHERE f.schedule_id = s.id)
               AND NOT EXISTS (
                        SELECT 1 FROM shift_overtimes o WHERE o.schedule_id = s.id AND o.updated_at >= s.end_at)
            ON CONFLICT (schedule_id) DO NOTHING
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final DataCipher cipher;
    private final ShiftTypeValues values;

    JdbcShiftOvertimeAsks(NamedParameterJdbcTemplate jdbc, DataCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
        this.values = new ShiftTypeValues(jdbc);
    }

    @Override
    public List<ShiftEnded> endedBetween(Instant since, Instant now, UUID after, int limit) {
        record Row(UUID id, UUID userId, ShiftTypeValues.Ref ref, boolean team, ShiftOvertime planned) {}
        List<Row> rows = jdbc.query(
                ENDED,
                new MapSqlParameterSource("since", since.atOffset(ZoneOffset.UTC))
                        .addValue("now", now.atOffset(ZoneOffset.UTC))
                        .addValue("after", after)
                        .addValue("limit", limit),
                (rs, rowNum) -> {
                    int minutes = rs.getInt("minutes");
                    boolean planned = !rs.wasNull();
                    byte[] note = rs.getBytes("note_enc");
                    Integer revision = rs.getObject("shift_type_revision", Integer.class);
                    return new Row(
                            rs.getObject("id", UUID.class),
                            rs.getObject("user_id", UUID.class),
                            new ShiftTypeValues.Ref(
                                    rs.getObject("shift_type_id", UUID.class),
                                    revision == null ? rs.getInt("current_revision") : revision),
                            rs.getObject("roster_id", UUID.class) != null,
                            planned
                                    ? new ShiftOvertime(
                                            minutes,
                                            ShiftOvertime.Side.valueOf(rs.getString("side")),
                                            note == null ? null : cipher.open(note))
                                    : null);
                });
        Map<ShiftTypeValues.Ref, ShiftTypeValues.Value> names =
                values.atAll(rows.stream().map(Row::ref).distinct().toList());
        return rows.stream()
                .map(row -> new ShiftEnded(
                        row.id(), row.userId(), names.get(row.ref()).name(), row.team(), row.planned()))
                .toList();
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
                INSERT INTO shift_overtime_asks (schedule_id, answer, answered_at)
                SELECT s.id, :answer, :at FROM schedules s
                 WHERE s.id = :scheduleId AND s.user_id = :userId AND s.deleted_at IS NULL
                ON CONFLICT (schedule_id) DO UPDATE
                   SET answer = EXCLUDED.answer, answered_at = EXCLUDED.answered_at
                """,
                new MapSqlParameterSource("scheduleId", scheduleId)
                        .addValue("userId", userId)
                        .addValue("answer", answer.name())
                        .addValue("at", at.atOffset(ZoneOffset.UTC)));
    }
}
