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

/** 이미 있는 개인 근무의 날 — 부분 유니크 인덱스({@code ux_schedules_shift_day})와 같은 조건(지운 일정 빼고)으로 읽는다. */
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
                SELECT shift_type_id, shift_date FROM schedules
                 WHERE shift_type_id IN (:typeIds) AND shift_date BETWEEN :from AND :to AND deleted_at IS NULL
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
