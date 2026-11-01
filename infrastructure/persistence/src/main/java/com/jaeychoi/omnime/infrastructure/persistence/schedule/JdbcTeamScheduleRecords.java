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
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 모임 일정의 기록. SQL로 쓴다 — 모임 칸은 일정 엔티티가 옮겨 적지 않는 칸이고(엔티티는 숨김 칸만 읽기 전용으로 안다), 응답 줄과
 * 회차별 빠짐은 일정 행의 {@code @Version}을 건드리면 안 된다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcTeamScheduleRecords implements TeamScheduleRecords {

    /**
     * 근무표 근무는 게시본 칸(빠진 칸 포함)이 가리키는 일정이다 — 그 근무표를 함께 읽는다(재설계 PR-C, 일정의 roster_id를 지웠다). 성격은 저장을
     * {@code SHIFT}로 하지만 모임 칸으로는 지금처럼 {@code PLAIN}으로 읽는다({@link #team}) — 응답·알림의 성격이 바뀌지 않게.
     */
    private static final String TEAM_COLUMNS =
            "SELECT id, user_id, team_id, team_audience, team_apply_open, team_hidden_at, team_category_type,"
                    + " team_handed_over_at, team_participants_can_edit,"
                    + " (SELECT c.roster_id FROM roster_cells c WHERE c.schedule_id = s.id) AS roster_id FROM schedules s"
                    + " WHERE s.deleted_at IS NULL";

    /** 근무표 근무의 저장된 성격. 모임 일정의 성격 목록(앱의 다섯)에는 없다. */
    static final String SHIFT_KIND = "SHIFT";

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    @Override
    public Optional<ScheduleTeam> teamOf(UUID scheduleId) {
        return jdbc
                .query(
                        TEAM_COLUMNS + " AND id = :id AND team_id IS NOT NULL",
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
                TEAM_COLUMNS + " AND id IN (:ids) AND team_id IS NOT NULL",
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
                       team_category_type = :categoryType, team_participants_can_edit = :participantsCanEdit
                 WHERE id = :id AND deleted_at IS NULL
                """,
                new MapSqlParameterSource("id", team.scheduleId())
                        .addValue("teamId", team.teamId())
                        .addValue("audience", team.audience().name())
                        .addValue("applyOpen", team.applyOpen())
                        // 근무표가 만든 근무의 성격은 근무다(① 근무 줄 ⇔ 성격 근무). 근무표 칸은 게시가 잇는다.
                        .addValue(
                                "categoryType",
                                team.isShift()
                                        ? SHIFT_KIND
                                        : team.categoryType().name())
                        .addValue("participantsCanEdit", team.participantsCanEdit()));
    }

    @Override
    public List<UUID> ofRoster(UUID rosterId) {
        return jdbc.queryForList(
                """
                SELECT s.id FROM roster_cells c JOIN schedules s ON s.id = c.schedule_id
                 WHERE c.roster_id = :rosterId AND s.deleted_at IS NULL ORDER BY s.id
                """,
                new MapSqlParameterSource("rosterId", rosterId),
                UUID.class);
    }

    @Override
    public List<ScheduleTeam> ofTeam(UUID teamId, TeamCategoryType type) {
        return jdbc.query(
                TEAM_COLUMNS + " AND team_id = :teamId AND team_category_type = :type ORDER BY start_at, id",
                new MapSqlParameterSource("teamId", teamId).addValue("type", type.name()),
                (rs, rowNum) -> team(rs));
    }

    @Override
    public List<ScheduleTeam> ofTeam(UUID teamId) {
        return jdbc.query(
                TEAM_COLUMNS + " AND team_id = :teamId ORDER BY start_at, id",
                new MapSqlParameterSource("teamId", teamId),
                (rs, rowNum) -> team(rs));
    }

    @Override
    public List<ScheduleTeam> involving(UUID teamId, UUID userId) {
        return jdbc.query(
                TEAM_COLUMNS
                        + """
                         AND s.team_id = :teamId
                           AND (s.user_id = :userId
                                OR EXISTS (SELECT 1 FROM schedule_members m
                                            WHERE m.schedule_id = s.id AND m.user_id = :userId)
                                OR EXISTS (SELECT 1 FROM team_schedule_requests r
                                            WHERE r.schedule_id = s.id AND r.user_id = :userId)
                                OR EXISTS (SELECT 1 FROM schedule_member_skips k
                                            WHERE k.schedule_id = s.id AND k.user_id = :userId))
                         ORDER BY s.start_at, s.id
                        """,
                new MapSqlParameterSource("teamId", teamId).addValue("userId", userId),
                (rs, rowNum) -> team(rs));
    }

    @Override
    public List<UUID> deletedInvolving(UUID teamId, UUID userId) {
        return jdbc.queryForList(
                """
                SELECT s.id FROM schedules s
                 WHERE s.team_id = :teamId AND s.deleted_at IS NOT NULL AND s.user_id <> :userId
                   AND (EXISTS (SELECT 1 FROM schedule_members m WHERE m.schedule_id = s.id AND m.user_id = :userId)
                        OR EXISTS (SELECT 1 FROM team_schedule_requests r
                                    WHERE r.schedule_id = s.id AND r.user_id = :userId)
                        OR EXISTS (SELECT 1 FROM schedule_member_skips k
                                    WHERE k.schedule_id = s.id AND k.user_id = :userId))
                 ORDER BY s.id
                """,
                new MapSqlParameterSource("teamId", teamId).addValue("userId", userId),
                UUID.class);
    }

    @Override
    public List<ScheduleTeam> inCalendarOf(UUID userId, Collection<UUID> teamIds) {
        if (teamIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                TEAM_COLUMNS
                        + """
                         AND s.team_id IN (:teamIds) AND s.team_hidden_at IS NULL
                           AND NOT EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = s.id)
                           AND (s.user_id = :userId
                                OR EXISTS (SELECT 1 FROM schedule_members m
                                            WHERE m.schedule_id = s.id AND m.user_id = :userId))
                        """,
                new MapSqlParameterSource("teamIds", teamIds).addValue("userId", userId),
                (rs, rowNum) -> team(rs));
    }

    /** 지운 일정에도 건다 — 모임이 숨은 동안 되살려도 숨은 채로 돌아오게. 풀기도 같다. */
    @Override
    public void hideTeam(UUID teamId, Instant at) {
        jdbc.update(
                "UPDATE schedules SET team_hidden_at = :at WHERE team_id = :teamId AND team_hidden_at IS NULL",
                new MapSqlParameterSource("teamId", teamId).addValue("at", utc(at)));
    }

    @Override
    public void unhideTeam(UUID teamId) {
        jdbc.update(
                "UPDATE schedules SET team_hidden_at = NULL WHERE team_id = :teamId AND team_hidden_at IS NOT NULL",
                new MapSqlParameterSource("teamId", teamId));
    }

    /**
     * 모임을 완전히 지울 때(삭제 대기가 끝남) 그 모임의 일정을 지움 표시로 남긴다({@link ScheduleDeletionSql#purgeTeam}). 모임 행보다
     * 먼저, 같은 트랜잭션에서 부른다. 되살리지 않는다 — 모임 없이 돌아올 모임 일정은 없다(삭제 대기 동안의 숨김이 그 모임의 되돌리기다).
     */
    @Override
    public int deleteTeam(UUID teamId) {
        return new ScheduleDeletionSql(jdbc).purgeTeam(teamId);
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
                   AND team_category_type IN (:types) AND deleted_at IS NULL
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

    @Override
    public void clearSkips(UUID scheduleId, UUID userId) {
        jdbc.update(
                "DELETE FROM schedule_member_skips WHERE schedule_id = :scheduleId AND user_id = :userId",
                member(scheduleId, userId));
    }

    @Override
    public Map<UUID, Set<LocalDate>> skipsOf(Collection<UUID> scheduleIds, UUID userId) {
        Map<UUID, Set<LocalDate>> found = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                """
                SELECT schedule_id, occurrence_date FROM schedule_member_skips
                 WHERE schedule_id IN (:ids) AND user_id = :userId
                """,
                new MapSqlParameterSource("ids", scheduleIds).addValue("userId", userId),
                rs -> {
                    found.computeIfAbsent(rs.getObject("schedule_id", UUID.class), ignored -> new HashSet<>())
                            .add(rs.getObject("occurrence_date", LocalDate.class));
                });
        return found;
    }

    @Override
    public Map<UUID, Map<LocalDate, Set<UUID>>> skipsFor(Collection<UUID> scheduleIds) {
        Map<UUID, Map<LocalDate, Set<UUID>>> found = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                "SELECT schedule_id, user_id, occurrence_date FROM schedule_member_skips WHERE schedule_id IN (:ids)",
                new MapSqlParameterSource("ids", scheduleIds),
                rs -> {
                    found.computeIfAbsent(rs.getObject("schedule_id", UUID.class), ignored -> new HashMap<>())
                            .computeIfAbsent(
                                    rs.getObject("occurrence_date", LocalDate.class), ignored -> new HashSet<>())
                            .add(rs.getObject("user_id", UUID.class));
                });
        return found;
    }

    @Override
    public Set<UUID> dismissedOf(Collection<UUID> scheduleIds, UUID userId) {
        if (scheduleIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.queryForList(
                """
                SELECT schedule_id FROM team_schedule_dismissals
                 WHERE schedule_id IN (:ids) AND user_id = :userId
                """,
                new MapSqlParameterSource("ids", scheduleIds).addValue("userId", userId),
                UUID.class));
    }

    @Override
    public void dismiss(UUID scheduleId, UUID userId, Instant at) {
        jdbc.update(
                """
                INSERT INTO team_schedule_dismissals (schedule_id, user_id, dismissed_at)
                VALUES (:scheduleId, :userId, :at)
                ON CONFLICT DO NOTHING
                """,
                member(scheduleId, userId).addValue("at", utc(at)));
    }

    @Override
    public void undismiss(UUID scheduleId, UUID userId) {
        jdbc.update(
                "DELETE FROM team_schedule_dismissals WHERE schedule_id = :scheduleId AND user_id = :userId",
                member(scheduleId, userId));
    }

    @Override
    public void clearDismissals(UUID teamId, UUID userId) {
        jdbc.update(
                """
                DELETE FROM team_schedule_dismissals d
                 USING schedules s
                 WHERE d.schedule_id = s.id AND s.team_id = :teamId AND d.user_id = :userId
                """,
                new MapSqlParameterSource("teamId", teamId).addValue("userId", userId));
    }

    /**
     * 모임 칸은 원래 일정에서 그대로 옮겨 적고, 요청·신청 줄과 기다리는 계열 다시 묻기는 새 id로 복사한다(사람마다 한 줄 고유라 새
     * 일정에도 한 줄). 기다리는 회차
     * 다시 묻기와 회차별 빠짐은 일정 칸만 바꿔 옮긴다 — 같은 사람·같은 회차라 부분 고유 색인에 걸리지 않는다. 관심 없음은 두
     * 부분 모두에 남도록 복사한다.
     */
    @Override
    public void splitOff(UUID fromScheduleId, UUID toScheduleId, LocalDate from) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("from", fromScheduleId)
                .addValue("to", toScheduleId)
                .addValue("day", from);
        transactions.executeWithoutResult(status -> {
            jdbc.update(
                    """
                    UPDATE schedules AS tail
                       SET team_id = source.team_id, team_audience = source.team_audience,
                           team_apply_open = source.team_apply_open, team_hidden_at = source.team_hidden_at,
                           team_category_type = source.team_category_type,
                           team_handed_over_at = source.team_handed_over_at,
                           team_participants_can_edit = source.team_participants_can_edit
                      FROM schedules AS source
                     WHERE tail.id = :to AND source.id = :from AND source.team_id IS NOT NULL
                       AND tail.deleted_at IS NULL AND source.deleted_at IS NULL
                    """,
                    params);
            List<TeamScheduleRequest> copied = jdbc.query(
                    """
                    SELECT * FROM team_schedule_requests
                     WHERE schedule_id = :from
                       AND (kind IN ('INVITE', 'APPLY')
                            OR (kind = 'RECONFIRM' AND status = 'PENDING' AND occurrence_date IS NULL))
                     ORDER BY created_at, id
                    """,
                    params,
                    (rs, rowNum) -> request(rs));
            for (TeamScheduleRequest request : copied) {
                save(new TeamScheduleRequest(
                        UuidV7.generate(),
                        toScheduleId,
                        request.userId(),
                        request.kind(),
                        null,
                        request.status(),
                        request.createdAt(),
                        request.decidedAt(),
                        request.decidedBy()));
            }
            jdbc.update(
                    """
                    UPDATE team_schedule_requests SET schedule_id = :to
                     WHERE schedule_id = :from AND kind = 'RECONFIRM' AND status = 'PENDING'
                       AND occurrence_date >= :day
                    """,
                    params);
            jdbc.update(
                    """
                    INSERT INTO team_schedule_dismissals (schedule_id, user_id, dismissed_at)
                    SELECT :to, user_id, dismissed_at FROM team_schedule_dismissals WHERE schedule_id = :from
                    ON CONFLICT DO NOTHING
                    """,
                    params);
            jdbc.update(
                    """
                    UPDATE schedule_member_skips SET schedule_id = :to
                     WHERE schedule_id = :from AND occurrence_date >= :day
                    """,
                    params);
        });
    }

    @Override
    public List<TeamScheduleRequest> pendingStartedBy(TeamRequestKind kind, Instant at, UUID after, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("kind", kind.name())
                .addValue("at", utc(at))
                .addValue("limit", limit);
        String cursor = "";
        if (after != null) {
            params.addValue("after", after);
            cursor = " AND r.id > :after";
        }
        return jdbc.query(
                """
                SELECT r.* FROM team_schedule_requests r
                  JOIN schedules s ON s.id = r.schedule_id
                 WHERE r.status = 'PENDING' AND r.kind = :kind AND s.start_at <= :at AND s.deleted_at IS NULL
                """
                        + cursor
                        + " ORDER BY r.id LIMIT :limit",
                params,
                (rs, rowNum) -> request(rs));
    }

    @Override
    public boolean expire(UUID requestId, Instant at) {
        return jdbc.update(
                        """
                        UPDATE team_schedule_requests
                           SET status = 'EXPIRED', decided_at = :at, decided_by = NULL
                         WHERE id = :id AND status = 'PENDING'
                        """,
                        new MapSqlParameterSource("id", requestId).addValue("at", utc(at)))
                > 0;
    }

    private static ScheduleTeam team(ResultSet rs) throws SQLException {
        OffsetDateTime hiddenAt = rs.getObject("team_hidden_at", OffsetDateTime.class);
        OffsetDateTime handedOverAt = rs.getObject("team_handed_over_at", OffsetDateTime.class);
        return new ScheduleTeam(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("team_id", UUID.class),
                TeamAudience.valueOf(rs.getString("team_audience")),
                rs.getBoolean("team_apply_open"),
                hiddenAt == null ? null : hiddenAt.toInstant(),
                SHIFT_KIND.equals(rs.getString("team_category_type"))
                        ? TeamCategoryType.PLAIN
                        : TeamCategoryType.valueOf(rs.getString("team_category_type")),
                handedOverAt == null ? null : handedOverAt.toInstant(),
                rs.getBoolean("team_participants_can_edit"),
                rs.getObject("roster_id", UUID.class));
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
