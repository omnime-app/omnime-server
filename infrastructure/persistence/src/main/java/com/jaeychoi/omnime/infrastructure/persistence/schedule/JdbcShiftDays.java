package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.shift.ShiftDayKey;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDays;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 이미 있는 개인 근무의 날 — 같은 날 같은 시간대 규칙(제약 트리거 {@code schedule_shifts_one_per_day})과 같은 조건(지운 일정 빼고)으로 근무 곁 줄에서
 * 읽는다. 개인 시간대는 종류(곧 사람)에 딸려 사람을 따로 걸지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcShiftDays implements ShiftDays {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Set<ShiftDayKey> taken(Collection<UUID> shiftTypeIds, LocalDate from, LocalDate to) {
        Set<ShiftDayKey> taken = new HashSet<>();
        if (shiftTypeIds.isEmpty()) {
            return taken;
        }
        jdbc.query(
                """
                SELECT f.shift_type_id, f.shift_date FROM schedule_shifts f JOIN schedules s ON s.id = f.schedule_id
                 WHERE f.shift_type_id IN (:typeIds) AND f.shift_date BETWEEN :from AND :to AND s.deleted_at IS NULL
                """,
                new MapSqlParameterSource("typeIds", shiftTypeIds)
                        .addValue("from", from)
                        .addValue("to", to),
                rs -> {
                    taken.add(new ShiftDayKey(
                            rs.getObject("shift_type_id", UUID.class), rs.getObject("shift_date", LocalDate.class)));
                });
        return taken;
    }
}
