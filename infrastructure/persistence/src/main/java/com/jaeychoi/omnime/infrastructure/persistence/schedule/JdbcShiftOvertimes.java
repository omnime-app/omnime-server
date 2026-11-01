package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.RemovedShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimes;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 근무의 연장 기록({@code shift_overtimes}, V20261031_2330). 메모는 잠가 둔다. 열쇠는 근무 일정 하나다(재설계 PR-C — 남긴 사람은 늘 일정 주인이라
 * 따로 적지 않는다). 읽기·쓰기는 일정 주인 = 보는 사람이고 일정이 살아 있는 줄만 — 지움 표시된 일정의 줄은 실리지 않는다(지움 표시로는 줄이 남아
 * 되살리면 돌아온다). 일정 주인이 바뀌면 넘기는 쪽이 줄을 지운다(JdbcTeamScheduleOwners) — 새 주인에게 옛 주인의 연장이 보이지 않게.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcShiftOvertimes implements ShiftOvertimes {

    private static final String MINE =
            """
            SELECT o.schedule_id, o.minutes, o.side, o.note_enc
              FROM shift_overtimes o
              JOIN schedules s ON s.id = o.schedule_id AND s.deleted_at IS NULL
             WHERE s.user_id = :userId AND o.schedule_id IN (:scheduleIds)
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final DataCipher cipher;

    @Override
    public Map<UUID, ShiftOvertime> mineOf(UUID userId, Collection<UUID> scheduleIds) {
        Map<UUID, ShiftOvertime> found = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return found;
        }
        jdbc.query(MINE, new MapSqlParameterSource("userId", userId).addValue("scheduleIds", scheduleIds), rs -> {
            found.put(rs.getObject("schedule_id", UUID.class), overtimeOf(rs));
        });
        return found;
    }

    @Override
    public Optional<ShiftOvertime> find(UUID scheduleId, UUID userId) {
        return Optional.ofNullable(mineOf(userId, List.of(scheduleId)).get(scheduleId));
    }

    @Override
    public Optional<Instant> recordedAt(UUID scheduleId, UUID userId) {
        return jdbc
                .query(
                        """
                        SELECT o.updated_at
                          FROM shift_overtimes o
                          JOIN schedules s ON s.id = o.schedule_id AND s.deleted_at IS NULL
                         WHERE s.user_id = :userId AND o.schedule_id = :scheduleId
                        """,
                        new MapSqlParameterSource("userId", userId).addValue("scheduleId", scheduleId),
                        (rs, rowNum) -> rs.getObject("updated_at", java.time.OffsetDateTime.class)
                                .toInstant())
                .stream()
                .findFirst();
    }

    @Override
    public void put(UUID scheduleId, UUID userId, ShiftOvertime overtime, Instant at) {
        jdbc.update(
                """
                INSERT INTO shift_overtimes (schedule_id, minutes, side, note_enc, created_at, updated_at)
                SELECT s.id, :minutes, :side, :note, :at, :at FROM schedules s
                 WHERE s.id = :scheduleId AND s.user_id = :userId AND s.deleted_at IS NULL
                ON CONFLICT (schedule_id) DO UPDATE
                   SET minutes = EXCLUDED.minutes, side = EXCLUDED.side, note_enc = EXCLUDED.note_enc,
                       updated_at = EXCLUDED.updated_at
                """,
                new MapSqlParameterSource("scheduleId", scheduleId)
                        .addValue("userId", userId)
                        .addValue("minutes", overtime.minutes())
                        .addValue("side", overtime.side().name())
                        .addValue("note", overtime.note() == null ? null : cipher.seal(overtime.note()))
                        .addValue("at", at.atOffset(ZoneOffset.UTC)));
    }

    @Override
    public boolean remove(UUID scheduleId, UUID userId) {
        return jdbc.update(
                        "DELETE FROM shift_overtimes o USING schedules s"
                                + " WHERE o.schedule_id = :scheduleId AND s.id = o.schedule_id AND s.user_id = :userId",
                        new MapSqlParameterSource("scheduleId", scheduleId).addValue("userId", userId))
                > 0;
    }

    @Override
    public List<RemovedShiftOvertime> removeAll(UUID scheduleId) {
        return jdbc.query(
                "DELETE FROM shift_overtimes o USING schedules s WHERE o.schedule_id = :scheduleId AND s.id = o.schedule_id"
                        + " RETURNING s.user_id, o.minutes",
                new MapSqlParameterSource("scheduleId", scheduleId),
                (rs, rowNum) -> new RemovedShiftOvertime(rs.getObject("user_id", UUID.class), rs.getInt("minutes")));
    }

    private ShiftOvertime overtimeOf(ResultSet rs) throws SQLException {
        byte[] note = rs.getBytes("note_enc");
        return new ShiftOvertime(
                rs.getInt("minutes"),
                ShiftOvertime.Side.valueOf(rs.getString("side")),
                note == null ? null : cipher.open(note));
    }
}
