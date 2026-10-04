package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 모임 일정의 기록. SQL로 쓴다 — 모임 칸은 일정 엔티티가 옮겨 적지 않는 칸이고(엔티티는 숨김 칸만 읽기 전용으로 안다), 응답 줄과
 * 회차별 빠짐은 일정 행의 {@code @Version}을 건드리면 안 된다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcTeamScheduleRecords implements TeamScheduleRecords {

    private static final String TEAM_COLUMNS =
            "SELECT id, user_id, team_id, team_audience, team_apply_open, team_hidden_at FROM schedules";

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Optional<ScheduleTeam> teamOf(UUID scheduleId) {
        return jdbc
                .query(
                        TEAM_COLUMNS + " WHERE id = :id AND team_id IS NOT NULL",
                        new MapSqlParameterSource("id", scheduleId),
                        (rs, rowNum) -> team(rs))
                .stream()
                .findFirst();
    }

    @Override
    public Map<UUID, ScheduleTeam> teamsOf(Collection<UUID> scheduleIds) {
        Map<UUID, ScheduleTeam> teams = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return teams;
        }
        jdbc.query(
                TEAM_COLUMNS + " WHERE id IN (:ids) AND team_id IS NOT NULL",
                new MapSqlParameterSource("ids", scheduleIds),
                rs -> {
                    ScheduleTeam team = team(rs);
                    teams.put(team.scheduleId(), team);
                });
        return teams;
    }

    @Override
    public List<TeamScheduleRequest> requestsOf(UUID scheduleId, UUID userId) {
        return jdbc.query(
                """
                SELECT * FROM team_schedule_requests
                 WHERE schedule_id = :scheduleId AND user_id = :userId
                 ORDER BY created_at, id
                """,
                member(scheduleId, userId),
                (rs, rowNum) -> request(rs));
    }

    @Override
    public void save(TeamScheduleRequest request) {
        jdbc.update(
                """
                INSERT INTO team_schedule_requests
                    (id, schedule_id, user_id, kind, occurrence_date, status, created_at, decided_at, decided_by)
                VALUES (:id, :scheduleId, :userId, :kind, :occurrenceDate, :status, :createdAt, :decidedAt, :decidedBy)
                ON CONFLICT (id) DO UPDATE SET
                    occurrence_date = EXCLUDED.occurrence_date,
                    status = EXCLUDED.status,
                    created_at = EXCLUDED.created_at,
                    decided_at = EXCLUDED.decided_at,
                    decided_by = EXCLUDED.decided_by
                """,
                member(request.scheduleId(), request.userId())
                        .addValue("id", request.id())
                        .addValue("kind", request.kind().name())
                        .addValue("occurrenceDate", request.occurrenceDate())
                        .addValue("status", request.status().name())
                        .addValue("createdAt", utc(request.createdAt()))
                        .addValue("decidedAt", utc(request.decidedAt()))
                        .addValue("decidedBy", request.decidedBy()));
    }

    @Override
    public Set<LocalDate> skipsOf(UUID scheduleId, UUID userId) {
        return new HashSet<>(jdbc.queryForList(
                """
                SELECT occurrence_date FROM schedule_member_skips
                 WHERE schedule_id = :scheduleId AND user_id = :userId
                """,
                member(scheduleId, userId),
                LocalDate.class));
    }

    @Override
    public void skip(UUID scheduleId, UUID userId, LocalDate occurrenceDate) {
        jdbc.update(
                """
                INSERT INTO schedule_member_skips (schedule_id, user_id, occurrence_date)
                VALUES (:scheduleId, :userId, :occurrenceDate)
                ON CONFLICT DO NOTHING
                """,
                member(scheduleId, userId).addValue("occurrenceDate", occurrenceDate));
    }

    private static ScheduleTeam team(ResultSet rs) throws SQLException {
        OffsetDateTime hiddenAt = rs.getObject("team_hidden_at", OffsetDateTime.class);
        return new ScheduleTeam(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("team_id", UUID.class),
                TeamAudience.valueOf(rs.getString("team_audience")),
                rs.getBoolean("team_apply_open"),
                hiddenAt == null ? null : hiddenAt.toInstant());
    }

    private static TeamScheduleRequest request(ResultSet rs) throws SQLException {
        OffsetDateTime decidedAt = rs.getObject("decided_at", OffsetDateTime.class);
        return new TeamScheduleRequest(
                rs.getObject("id", UUID.class),
                rs.getObject("schedule_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                TeamRequestKind.valueOf(rs.getString("kind")),
                rs.getObject("occurrence_date", LocalDate.class),
                TeamRequestStatus.valueOf(rs.getString("status")),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                decidedAt == null ? null : decidedAt.toInstant(),
                rs.getObject("decided_by", UUID.class));
    }

    private static OffsetDateTime utc(Instant at) {
        return at == null ? null : at.atOffset(ZoneOffset.UTC);
    }

    private static MapSqlParameterSource member(UUID scheduleId, UUID userId) {
        return new MapSqlParameterSource().addValue("scheduleId", scheduleId).addValue("userId", userId);
    }
}
