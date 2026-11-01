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
import com.jaeychoi.omnime.infrastructure.persistence.team.VisibleTeams;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 모임 일정의 기록. SQL로 쓴다 — 모임 곁 줄({@code team_schedules}·{@code team_schedule_invites}, 재설계 PR-D)은 일정 엔티티가 모르는 표이고, 응답
 * 줄과 회차별 빠짐은 일정 행의 {@code @Version}을 건드리면 안 된다.
 *
 * <p>모임 칸으로 읽는 값 중 둘은 다른 표에서 온다: 숨김은 모임 상태(삭제 대기 · 지움 · 운영자 숨김, {@link VisibleTeams#hidesSchedules}), 넘긴 때는
 * 수정 기록의 마지막 {@code HANDED_OVER} 줄이다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcTeamScheduleRecords implements TeamScheduleRecords {

    /**
     * 근무표 근무는 게시본 칸(빠진 칸 포함)이 가리키는 일정이다 — 그 근무표를 함께 읽는다(재설계 PR-C, 일정의 roster_id를 지웠다). 성격은 저장을
     * {@code SHIFT}로 하지만 모임 칸으로는 지금처럼 {@code PLAIN}으로 읽는다({@link #team}) — 응답·알림의 성격이 바뀌지 않게.
     */
    private static final String TEAM_COLUMNS =
            "SELECT s.id, s.user_id, ts.team_id, ts.kind, ts.participants_can_edit, i.scope,"
                    + " CASE WHEN " + VisibleTeams.hidesSchedules("t")
                    + " THEN COALESCE(t.deleted_at, t.moderated_hidden_at, t.delete_requested_at) END AS hidden_at,"
                    + " (SELECT MAX(h.created_at) FROM schedule_edit_history h"
                    + " WHERE h.schedule_id = s.id AND h.kind = 'HANDED_OVER') AS handed_over_at,"
                    + " (SELECT c.roster_id FROM roster_cells c WHERE c.schedule_id = s.id) AS roster_id"
                    + " FROM schedules s JOIN team_schedules ts ON ts.schedule_id = s.id JOIN teams t ON t.id = ts.team_id"
                    + " LEFT JOIN team_schedule_invites i ON i.schedule_id = s.id"
                    + " WHERE s.deleted_at IS NULL";

    /** 근무표 근무의 저장된 성격. 모임 일정의 성격 목록(앱의 다섯)에는 없다. */
    static final String SHIFT_KIND = "SHIFT";

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    @Override
    public Optional<ScheduleTeam> teamOf(UUID scheduleId) {
        return jdbc
                .query(
                        TEAM_COLUMNS + " AND s.id = :id",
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
        jdbc.query(TEAM_COLUMNS + " AND s.id IN (:ids)", new MapSqlParameterSource("ids", scheduleIds), rs -> {
            ScheduleTeam team = team(rs);
            teams.put(team.scheduleId(), team);
        });
        return teams;
    }

    /** 모임 곁 줄을 쓰고(있으면 바꾸고), 근무표 근무가 아니면 누구에게 줄도 쓴다. 근무표 근무는 누구에게 줄이 없다. */
    @Override
    public void attach(ScheduleTeam team) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", team.scheduleId())
                .addValue("teamId", team.teamId())
                // 근무표가 만든 근무의 성격은 근무다(① 근무 줄 ⇔ 성격 근무). 근무표 칸은 게시가 잇는다.
                .addValue(
                        "kind",
                        team.isShift() ? SHIFT_KIND : team.categoryType().name())
                .addValue("participantsCanEdit", team.participantsCanEdit())
                .addValue("scope", scopeOf(team));
        int written = jdbc.update(
                """
                INSERT INTO team_schedules (schedule_id, team_id, kind, participants_can_edit)
                SELECT :id, :teamId, :kind, :participantsCanEdit
                 WHERE EXISTS (SELECT 1 FROM schedules WHERE id = :id AND deleted_at IS NULL)
                ON CONFLICT (schedule_id) DO UPDATE SET
                    team_id = EXCLUDED.team_id, kind = EXCLUDED.kind, participants_can_edit = EXCLUDED.participants_can_edit
                """,
                params);
        if (written == 0) {
            return;
        }
        // 모임 일정의 모양(설계 7절 ScheduleShape): 종류·색이 없고(모임 색), 기념일 곁 줄은 모임 성격이 기념일일 때만 둔다 — 갓 만든 모임 일정은
        // 모임 곁 줄 없이 먼저 저장되어 기념일 값을 그대로 들고 온다(ScheduleBaseSides.syncAnniversary).
        jdbc.update(
                """
                UPDATE schedules SET category_id = NULL, color = NULL
                 WHERE id = :id AND deleted_at IS NULL AND (category_id IS NOT NULL OR color IS NOT NULL)
                """,
                params);
        if (!"ANNIVERSARY".equals(params.getValue("kind"))) {
            jdbc.update("DELETE FROM schedule_anniversaries WHERE schedule_id = :id", params);
        }
        if (team.isShift()) {
            jdbc.update("DELETE FROM team_schedule_invites WHERE schedule_id = :id", params);
            return;
        }
        jdbc.update(
                """
                INSERT INTO team_schedule_invites (schedule_id, scope) VALUES (:id, :scope)
                ON CONFLICT (schedule_id) DO UPDATE SET scope = EXCLUDED.scope
                """,
                params);
    }

    /** 누구에게 + 신청 받기 → 범위 하나. 모두에게 보낸 일정은 늘 신청을 받는다. */
    private static String scopeOf(ScheduleTeam team) {
        if (team.audience() == TeamAudience.ALL) {
            return "ALL";
        }
        return team.applyOpen() ? "SELECTED_OPEN" : "SELECTED_CLOSED";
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
                TEAM_COLUMNS + " AND ts.team_id = :teamId AND ts.kind = :type ORDER BY s.start_at, s.id",
                new MapSqlParameterSource("teamId", teamId).addValue("type", type.name()),
                (rs, rowNum) -> team(rs));
    }

    @Override
    public List<ScheduleTeam> ofTeam(UUID teamId) {
        return jdbc.query(
                TEAM_COLUMNS + " AND ts.team_id = :teamId ORDER BY s.start_at, s.id",
                new MapSqlParameterSource("teamId", teamId),
                (rs, rowNum) -> team(rs));
    }

    @Override
    public List<ScheduleTeam> involving(UUID teamId, UUID userId) {
        return jdbc.query(
                TEAM_COLUMNS
                        + """
                         AND ts.team_id = :teamId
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
                SELECT s.id FROM schedules s JOIN team_schedules ts ON ts.schedule_id = s.id
                 WHERE ts.team_id = :teamId AND s.deleted_at IS NOT NULL AND s.user_id <> :userId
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
                        + " AND ts.team_id IN (:teamIds) AND NOT " + VisibleTeams.hidesSchedules("t")
                        + """
                           AND NOT EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = s.id)
                           AND (s.user_id = :userId
                                OR EXISTS (SELECT 1 FROM schedule_members m
                                            WHERE m.schedule_id = s.id AND m.user_id = :userId))
                        """,
                new MapSqlParameterSource("teamIds", teamIds).addValue("userId", userId),
                (rs, rowNum) -> team(rs));
    }

    /**
     * 모임을 완전히 지울 때(삭제 대기가 끝남) 그 모임의 일정을 지움 표시로 남긴다({@link ScheduleDeletionSql#purgeTeam}). 모임의 지움 표시와
     * 같은 트랜잭션에서 부른다. 되살리지 않는다 — 모임 없이 돌아올 모임 일정은 없다(삭제 대기 동안의 숨김이 그 모임의 되돌리기다).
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
                "SELECT s.id FROM schedules s JOIN team_schedules ts ON ts.schedule_id = s.id JOIN teams t ON t.id = ts.team_id"
                        + " WHERE s.user_id = :ownerId AND NOT " + VisibleTeams.hidesSchedules("t")
                        + " AND ts.kind IN (:types) AND s.deleted_at IS NULL",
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
                 USING team_schedules ts
                 WHERE d.schedule_id = ts.schedule_id AND ts.team_id = :teamId AND d.user_id = :userId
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
            int attached = jdbc.update(
                    """
                    INSERT INTO team_schedules (schedule_id, team_id, kind, participants_can_edit)
                    SELECT :to, source.team_id, source.kind, source.participants_can_edit
                      FROM team_schedules source
                     WHERE source.schedule_id = :from
                       AND EXISTS (SELECT 1 FROM schedules s WHERE s.id = :from AND s.deleted_at IS NULL)
                       AND EXISTS (SELECT 1 FROM schedules s WHERE s.id = :to AND s.deleted_at IS NULL)
                    ON CONFLICT (schedule_id) DO UPDATE SET
                        team_id = EXCLUDED.team_id, kind = EXCLUDED.kind, participants_can_edit = EXCLUDED.participants_can_edit
                    """,
                    params);
            if (attached > 0) {
                jdbc.update(
                        """
                        INSERT INTO team_schedule_invites (schedule_id, scope)
                        SELECT :to, scope FROM team_schedule_invites WHERE schedule_id = :from
                        ON CONFLICT (schedule_id) DO UPDATE SET scope = EXCLUDED.scope
                        """,
                        params);
                // 넘긴 때(수정 기록의 HANDED_OVER)도 뒷부분이 이어 받는다 — 기록 복사(RecordScheduleEdit.split)가 이미 옮겼으면 그대로 둔다.
                jdbc.update(
                        """
                        INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at)
                        SELECT gen_random_uuid(), :to, h.editor_id, h.kind, NULL, h.created_at
                          FROM schedule_edit_history h
                         WHERE h.schedule_id = :from AND h.kind = 'HANDED_OVER'
                           AND NOT EXISTS (SELECT 1 FROM schedule_edit_history t
                                            WHERE t.schedule_id = :to AND t.kind = 'HANDED_OVER')
                        """,
                        params);
            }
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

    /** 누구에게 줄이 없으면(근무표 근무) 고른 멤버·신청 꺼짐으로 읽는다 — 옛 칸에 그렇게 채웠던 값이다. */
    private static ScheduleTeam team(ResultSet rs) throws SQLException {
        OffsetDateTime hiddenAt = rs.getObject("hidden_at", OffsetDateTime.class);
        OffsetDateTime handedOverAt = rs.getObject("handed_over_at", OffsetDateTime.class);
        String scope = rs.getString("scope");
        return new ScheduleTeam(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("team_id", UUID.class),
                "ALL".equals(scope) ? TeamAudience.ALL : TeamAudience.SELECTED,
                "ALL".equals(scope) || "SELECTED_OPEN".equals(scope),
                hiddenAt == null ? null : hiddenAt.toInstant(),
                SHIFT_KIND.equals(rs.getString("kind"))
                        ? TeamCategoryType.PLAIN
                        : TeamCategoryType.valueOf(rs.getString("kind")),
                handedOverAt == null ? null : handedOverAt.toInstant(),
                rs.getBoolean("participants_can_edit"),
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
