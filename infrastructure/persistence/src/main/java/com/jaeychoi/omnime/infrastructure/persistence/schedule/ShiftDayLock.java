package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.shift.ShiftAlreadyExistsException;

/**
 * 같은 날 같은 시간대 근무는 사람마다 하나 — 그 시간대 줄({@code shift_types})을 잠그고 먼저 본다(재설계 4-2의 빠른 길). 잠근 동안 다른 쓰기는 같은
 * 시간대의 근무를 넣지 못하므로, 본 결과가 커밋까지 맞다. 마지막 지킴은 제약 트리거 {@code schedule_shifts_one_per_day}(지연 검사)다 — 이 잠금을 잊은
 * 길도 커밋에서 막힌다.
 *
 * <p>잠금 차례는 시간대 id 차례다 — 여러 시간대를 함께 잠그는 두 쓰기가 서로를 기다리지 않게.
 */
final class ShiftDayLock {

    /** 같은 사람의 같은 시간대·같은 날 근무 하나. */
    record Day(UUID scheduleId, UUID ownerId, UUID shiftTypeId, LocalDate date) {}

    private final NamedParameterJdbcTemplate jdbc;

    ShiftDayLock(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 시간대 줄을 잠그고, 그 날들에 이 일정들 말고 살아 있는 같은 사람의 근무가 있으면 막는다. 요청 안에서 둘이 겹쳐도 막는다.
     *
     * @throws ShiftAlreadyExistsException 이미 있다
     */
    void lockAndRequireFree(Collection<Day> days) {
        if (days.isEmpty()) {
            return;
        }
        List<UUID> types =
                days.stream().map(Day::shiftTypeId).distinct().sorted().toList();
        jdbc.queryForList(
                "SELECT id FROM shift_types WHERE id IN (:types) ORDER BY id FOR UPDATE",
                new MapSqlParameterSource("types", types),
                UUID.class);
        if (days.stream()
                        .map(day -> List.of(day.ownerId(), day.shiftTypeId(), day.date()))
                        .distinct()
                        .count()
                < days.size()) {
            throw new ShiftAlreadyExistsException(null);
        }
        List<UUID> self = days.stream().map(Day::scheduleId).toList();
        for (Day day : days) {
            Boolean taken = jdbc.queryForObject(
                    """
                    SELECT EXISTS (SELECT 1 FROM schedule_shifts f JOIN schedules s ON s.id = f.schedule_id
                                    WHERE f.shift_type_id = :type AND f.shift_date = :date AND s.user_id = :owner
                                      AND s.deleted_at IS NULL AND f.schedule_id NOT IN (:self))
                    """,
                    new MapSqlParameterSource("type", day.shiftTypeId())
                            .addValue("date", day.date())
                            .addValue("owner", day.ownerId())
                            .addValue("self", self),
                    Boolean.class);
            if (Boolean.TRUE.equals(taken)) {
                throw new ShiftAlreadyExistsException(null);
            }
        }
    }
}
