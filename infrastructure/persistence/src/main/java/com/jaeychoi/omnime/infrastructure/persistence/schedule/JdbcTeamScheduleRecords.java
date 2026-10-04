package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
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
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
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
            "SELECT id, user_id, team_id, team_audience, team_apply_open, team_hidden_at, team_category_type FROM schedules";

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
    public void attach(ScheduleTeam team) {
        jdbc.update(
                """
                UPDATE schedules
                   SET team_id = :teamId, team_audience = :audience, team_apply_open = :applyOpen,
                       team_category_type = :categoryType
                 WHERE id = :id
                """,
                new MapSqlParameterSource("id", team.scheduleId())
                        .addValue("teamId", team.teamId())
                        .addValue("audience", team.audience().name())
                        .addValue("applyOpen", team.applyOpen())
                        .addValue("categoryType", team.categoryType().name()));
    }

    @Override
    public List<ScheduleTeam> ofTeam(UUID teamId, TeamCategoryType type) {
        return jdbc.query(
                TEAM_COLUMNS + " WHERE team_id = :teamId AND team_category_type = :type ORDER BY start_at, id",
                new MapSqlParameterSource("teamId", teamId).addValue("type", type.name()),
                (rs, rowNum) -> team(rs));
    }

    @Override
    public Set<UUID> ownedOfTypes(UUID ownerId, Set<TeamCategoryType> types) {
        if (types.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.queryForList(
                """
                SELECT id FROM schedules
                 WHERE user_id = :ownerId AND team_id IS NOT NULL AND team_hidden_at IS NULL
                   AND team_category_type IN (:types)
                """,
                new MapSqlParameterSource("ownerId", ownerId)
                        .addValue("types", types.stream().map(Enum::name).toList()),
                UUID.class));
    }

    @Override
    public Map<UUID, List<TeamScheduleRequest>> requestsOf(Collection<UUID> scheduleIds, UUID userId) {
        Map<UUID, List<TeamScheduleRequest>> found = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                """
                SELECT * FROM team_schedule_requests
                 WHERE schedule_id IN (:ids) AND user_id = :userId
                 ORDER BY created_at, id
                """,
                new MapSqlParameterSource("ids", scheduleIds).addValue("userId", userId),
                rs -> {
                    TeamScheduleRequest request = request(rs);
                    found.computeIfAbsent(request.scheduleId(), ignored -> new ArrayList<>())
                            .add(request);
                });
        return found;
    }

    @Override
    public List<TeamScheduleRequest> requestsFor(UUID scheduleId) {
        return jdbc.query(
                "SELECT * FROM team_schedule_requests WHERE schedule_id = :scheduleId ORDER BY created_at, id",
                new MapSqlParameterSource("scheduleId", scheduleId),
                (rs, rowNum) -> request(rs));
    }

    @Override
    public Map<UUID, Integer> pendingApplicationCountsOf(Collection<UUID> scheduleIds) {
        Map<UUID, Integer> counts = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return counts;
        }
        jdbc.query(
                """
                SELECT schedule_id, COUNT(*) AS pending FROM team_schedule_requests
                 WHERE schedule_id IN (:ids) AND kind = 'APPLY' AND status = 'PENDING'
                 GROUP BY schedule_id
                """,
                new MapSqlParameterSource("ids", scheduleIds),
                rs -> {
                    counts.put(rs.getObject("schedule_id", UUID.class), rs.getInt("pending"));
                });
        return counts;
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
    public void delete(TeamScheduleRequest request) {
        jdbc.update("DELETE FROM team_schedule_requests WHERE id = :id", new MapSqlParameterSource("id", request.id()));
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
                hiddenAt == null ? null : hiddenAt.toInstant(),
                TeamCategoryType.valueOf(rs.getString("team_category_type")));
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
