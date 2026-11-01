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
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.sharing.together.CheckPeriod;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherLedger;

import lombok.RequiredArgsConstructor;

/**
 * 완료 체크({@code schedule_checks})와 함께하는 챌린지의 기간. 체크는 (일정, 회차, 사람)마다 한 줄 — 혼자 하는 일정의 완료는 주인의 줄이고, 함께하는
 * 챌린지는 사람마다다(재설계 PR-E: 완료 기록과 사람마다 체크를 이 표 하나로). 기간은 {@link CheckPeriodsSql}이 멤버 행과 함께 적고, 여기서는 읽기만
 * 한다.
 */
@RequiredArgsConstructor
class JdbcTogetherLedger implements TogetherLedger {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public void check(UUID scheduleId, LocalDate occurredOn, UUID userId, Instant at) {
        jdbc.update(
                """
                INSERT INTO schedule_checks (schedule_id, occurred_on, user_id, checked_at)
                VALUES (:scheduleId, :date, :userId, :at)
                ON CONFLICT DO NOTHING
                """,
                check(scheduleId, occurredOn, userId).addValue("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC)));
    }

    @Override
    public void uncheck(UUID scheduleId, LocalDate occurredOn, UUID userId) {
        jdbc.update(
                """
                DELETE FROM schedule_checks
                 WHERE schedule_id = :scheduleId AND occurred_on = :date AND user_id = :userId
                """,
                check(scheduleId, occurredOn, userId));
    }

    @Override
    public void checkAsOwner(UUID scheduleId, LocalDate occurredOn, Instant at) {
        jdbc.update(
                """
                INSERT INTO schedule_checks (schedule_id, occurred_on, user_id, checked_at)
                SELECT id, :date, user_id, :at FROM schedules WHERE id = :scheduleId AND user_id IS NOT NULL AND deleted_at IS NULL
                ON CONFLICT DO NOTHING
                """,
                new MapSqlParameterSource("scheduleId", scheduleId)
                        .addValue("date", occurredOn)
                        .addValue("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC)));
    }

    @Override
    public void uncheckAll(UUID scheduleId, LocalDate occurredOn) {
        jdbc.update(
                "DELETE FROM schedule_checks WHERE schedule_id = :scheduleId AND occurred_on = :date",
                new MapSqlParameterSource("scheduleId", scheduleId).addValue("date", occurredOn));
    }

    @Override
    public Map<UUID, Map<LocalDate, List<UUID>>> checksIn(Collection<UUID> scheduleIds, LocalDate from, LocalDate to) {
        return read(scheduleIds, " AND occurred_on BETWEEN :from AND :to", from, to);
    }

    @Override
    public Map<UUID, Map<LocalDate, List<UUID>>> checksSince(Collection<UUID> scheduleIds, LocalDate from) {
        return from == null
                ? read(scheduleIds, "", null, null)
                : read(scheduleIds, " AND occurred_on >= :from", from, null);
    }

    @Override
    public Set<UUID> checkedAmong(Collection<UUID> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jdbc.queryForList(
                "SELECT DISTINCT schedule_id FROM schedule_checks WHERE schedule_id IN (:ids)",
                new MapSqlParameterSource("ids", Set.copyOf(scheduleIds)),
                UUID.class));
    }

    /** 일정마다, 회차(원래 날짜)마다 체크한 사람을 체크한 순으로. {@code (schedule_id, occurred_on, user_id)} 기본 키의 앞 칸을 탄다. */
    private Map<UUID, Map<LocalDate, List<UUID>>> read(
            Collection<UUID> scheduleIds, String range, LocalDate from, LocalDate to) {
        Map<UUID, Map<LocalDate, List<UUID>>> found = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                "SELECT schedule_id, occurred_on, user_id FROM schedule_checks WHERE schedule_id IN (:ids)" + range
                        + " ORDER BY checked_at, user_id",
                new MapSqlParameterSource("ids", Set.copyOf(scheduleIds))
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
