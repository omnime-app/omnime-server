package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.sharing.together.CheckPeriod;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherLedger;

import lombok.RequiredArgsConstructor;

/** 함께하는 챌린지의 체크와 기간. 기간은 {@link CheckPeriodsSql}이 멤버 행과 함께 적고, 여기서는 읽기만 한다. */
@RequiredArgsConstructor
class JdbcTogetherLedger implements TogetherLedger {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public void check(UUID scheduleId, LocalDate occurredOn, UUID userId, Instant at) {
        jdbc.update(
                """
                INSERT INTO schedule_member_checks (schedule_id, occurred_on, user_id, checked_at)
                VALUES (:scheduleId, :date, :userId, :at)
                ON CONFLICT DO NOTHING
                """,
                check(scheduleId, occurredOn, userId).addValue("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC)));
    }

    @Override
    public void uncheck(UUID scheduleId, LocalDate occurredOn, UUID userId) {
        jdbc.update(
                """
                DELETE FROM schedule_member_checks
                 WHERE schedule_id = :scheduleId AND occurred_on = :date AND user_id = :userId
                """,
                check(scheduleId, occurredOn, userId));
    }

    @Override
    public Map<UUID, Map<LocalDate, List<UUID>>> checksIn(Collection<UUID> scheduleIds, LocalDate from, LocalDate to) {
        Map<UUID, Map<LocalDate, List<UUID>>> found = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                """
                SELECT schedule_id, occurred_on, user_id FROM schedule_member_checks
                 WHERE schedule_id IN (:ids) AND occurred_on BETWEEN :from AND :to
                 ORDER BY checked_at, user_id
                """,
                new MapSqlParameterSource("ids", scheduleIds)
                        .addValue("from", from)
                        .addValue("to", to),
                rs -> {
                    found.computeIfAbsent(rs.getObject("schedule_id", UUID.class), id -> new HashMap<>())
                            .computeIfAbsent(rs.getObject("occurred_on", LocalDate.class), date -> new ArrayList<>())
                            .add(rs.getObject("user_id", UUID.class));
                });
        return found;
    }

    @Override
    public Map<UUID, UUID> ownersOfSchedulesWithOpenPeriods() {
        Map<UUID, UUID> found = new HashMap<>();
        jdbc.query(
                """
                SELECT DISTINCT p.schedule_id, s.user_id FROM schedule_member_periods p
                  JOIN schedules s ON s.id = p.schedule_id
                 WHERE p.ended_at IS NULL AND s.deleted_at IS NULL
                """,
                rs -> {
                    found.put(rs.getObject("schedule_id", UUID.class), rs.getObject("user_id", UUID.class));
                });
        return found;
    }

    @Override
    public Map<UUID, List<CheckPeriod>> periodsOf(Collection<UUID> scheduleIds) {
        Map<UUID, List<CheckPeriod>> found = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                """
                SELECT schedule_id, user_id, started_at, ended_at FROM schedule_member_periods
                 WHERE schedule_id IN (:ids) ORDER BY started_at
                """,
                new MapSqlParameterSource("ids", scheduleIds),
                rs -> {
                    OffsetDateTime ended = rs.getObject("ended_at", OffsetDateTime.class);
                    found.computeIfAbsent(rs.getObject("schedule_id", UUID.class), id -> new ArrayList<>())
                            .add(new CheckPeriod(
                                    rs.getObject("user_id", UUID.class),
                                    rs.getObject("started_at", OffsetDateTime.class)
                                            .toInstant(),
                                    ended == null ? null : ended.toInstant()));
                });
        return found;
    }

    private static MapSqlParameterSource check(UUID scheduleId, LocalDate date, UUID userId) {
        return new MapSqlParameterSource("scheduleId", scheduleId)
                .addValue("date", date)
                .addValue("userId", userId);
    }
}
