package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleScope;
import com.jaeychoi.omnime.infrastructure.persistence.team.VisibleTeams;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 모임 일정 목록. <b>근무표가 만든 근무(게시본 칸이 가리키는 일정, 빠진 칸 포함)는 뺀다</b> — 사람마다 하나씩이라 목록을 덮고, 근무는 근무표 카드로 보인다.
 * 서버가 빼므로 옛 앱에도 그대로다. id만 고른다 — 제목은 잠가 둔 글이라 일정 저장소가 푼다. 예정·지난 판정은 일정 검색과 같다(반복 계열은 반복 끝).
 * 모임 일정 목록은 모임 곁 줄의 {@code (team_id)} 색인으로 그 모임 일정을 고르고 일정 PK로 잇는다(재설계 PR-D — 일정의 모임 칸을 곁 표로 옮겼다).
 * 숨김은 모임 상태로 본다({@link VisibleTeams}).
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcTeamScheduleQueries implements TeamScheduleQueries {

    /**
     * 차단 관계인 사람이 만든 일정은 내가 참석자가 아니면 보이지 않는다(기획 2026-10-08 S1′·S2′) — 일정 상세의 문
     * ({@code ResolveScheduleAccess})과 같은 규칙이다. 그대로 두기로 한 일정은 참석자라 남는다.
     */
    private static final String BLOCK_HIDDEN =
            """
             AND (s.user_id = :viewer
                  OR EXISTS (SELECT 1 FROM schedule_members m WHERE m.schedule_id = s.id AND m.user_id = :viewer)
                  OR NOT EXISTS (SELECT 1 FROM user_blocks b
                                  WHERE (b.blocker_id = :viewer AND b.blocked_id = s.user_id)
                                     OR (b.blocker_id = s.user_id AND b.blocked_id = :viewer)))
            """;

    /** {@link com.jaeychoi.omnime.domain.schedule.team.MyPlace}가 보이는 자리와 같은 조건. */
    private static final String VISIBLE =
            """
             AND (:teamOwner
                  OR s.user_id = :viewer
                  OR ts.kind = 'ANNIVERSARY'
                  OR i.scope IN ('ALL', 'SELECTED_OPEN')
                  OR EXISTS (SELECT 1 FROM schedule_members m WHERE m.schedule_id = s.id AND m.user_id = :viewer)
                  OR EXISTS (SELECT 1 FROM team_schedule_requests r
                              WHERE r.schedule_id = s.id AND r.user_id = :viewer
                                AND ((r.kind = 'INVITE' AND r.status IN ('PENDING', 'DECLINED', 'EXPIRED'))
                                     OR (r.kind = 'APPLY' AND r.status IN ('PENDING', 'DECLINED')))))
            """
                    + BLOCK_HIDDEN;

    private static final String UPCOMING =
            """
             AND (COALESCE(s.end_at, s.start_at) >= :anchor
                  OR (s.recurrence_rule IS NOT NULL AND s.recurrence_rule <> 'NONE'
                      AND (s.recurrence_end_at IS NULL OR s.recurrence_end_at >= :anchor)))
            """;

    private static final String PAST =
            """
             AND COALESCE(s.end_at, s.start_at) < :anchor
             AND (s.recurrence_rule IS NULL OR s.recurrence_rule = 'NONE'
                  OR (s.recurrence_end_at IS NOT NULL AND s.recurrence_end_at < :anchor))
            """;

    /** 응답 줄과 그 일정 — 숨지 않은 모임의 모임 일정만. */
    private static final String REQUEST_IN_SHOWN_TEAM =
            "SELECT r.* FROM team_schedule_requests r JOIN schedules s ON s.id = r.schedule_id AND s.deleted_at IS NULL"
                    + " JOIN team_schedules ts ON ts.schedule_id = s.id"
                    + " JOIN teams t ON t.id = ts.team_id AND NOT " + VisibleTeams.hidesSchedules("t");

    /** 이 모임의, 숨지 않은 모임 일정(모임이 삭제 대기·지움·운영자 숨김이 아니다). */
    private static final String IN_TEAM =
            "SELECT s.id FROM team_schedules ts JOIN schedules s ON s.id = ts.schedule_id JOIN teams t ON t.id = ts.team_id"
                    + " LEFT JOIN team_schedule_invites i ON i.schedule_id = ts.schedule_id"
                    + " WHERE ts.team_id = :teamId AND s.deleted_at IS NULL AND NOT "
                    + VisibleTeams.hidesSchedules("t");

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public List<UUID> visibleIn(
            UUID teamId,
            UUID viewer,
            boolean teamOwner,
            TeamScheduleScope scope,
            OffsetDateTime anchor,
            ScheduleCursor after,
            int limit) {
        boolean upcoming = scope == TeamScheduleScope.UPCOMING;
        MapSqlParameterSource params = new MapSqlParameterSource("teamId", teamId)
                .addValue("viewer", viewer)
                .addValue("teamOwner", teamOwner)
                .addValue("anchor", utc(anchor))
                .addValue("limit", limit);
        String cursor = "";
        if (after != null) {
            cursor = upcoming
                    ? " AND (s.start_at, s.id) > (:cursorStartAt, :cursorId)"
                    : " AND (s.start_at, s.id) < (:cursorStartAt, :cursorId)";
            params.addValue("cursorStartAt", utc(after.startAt())).addValue("cursorId", after.id());
        }
        return jdbc.queryForList(
                IN_TEAM
                        + " AND s.deleted_at IS NULL"
                        + " AND NOT EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = s.id)"
                        + VISIBLE
                        + (upcoming ? UPCOMING : PAST)
                        + cursor
                        + (upcoming ? " ORDER BY s.start_at ASC, s.id ASC" : " ORDER BY s.start_at DESC, s.id DESC")
                        + " LIMIT :limit",
                params,
                UUID.class);
    }

    @Override
    public List<UUID> dismissedUpcomingIn(UUID teamId, UUID viewer, OffsetDateTime anchor) {
        return jdbc.queryForList(
                IN_TEAM
                        + """
                   AND EXISTS (SELECT 1 FROM team_schedule_dismissals d WHERE d.schedule_id = s.id AND d.user_id = :viewer)
                   AND s.deleted_at IS NULL AND NOT EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = s.id)
                """
                        + BLOCK_HIDDEN
                        + UPCOMING,
                new MapSqlParameterSource("teamId", teamId)
                        .addValue("viewer", viewer)
                        .addValue("anchor", utc(anchor)),
                UUID.class);
    }

    @Override
    public Map<UUID, Integer> openUpcomingCountsIn(Collection<UUID> teamIds, OffsetDateTime anchor) {
        if (teamIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Integer> counts = new HashMap<>();
        jdbc.query(
                "SELECT ts.team_id, COUNT(*) AS upcoming FROM team_schedules ts JOIN schedules s ON s.id = ts.schedule_id"
                        + " JOIN teams t ON t.id = ts.team_id"
                        + " JOIN team_schedule_invites i ON i.schedule_id = ts.schedule_id AND i.scope = 'ALL'"
                        + " WHERE ts.team_id IN (:teamIds) AND NOT " + VisibleTeams.hidesSchedules("t")
                        + """
                   AND s.deleted_at IS NULL
                   AND NOT EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = s.id)
                """
                        + UPCOMING
                        + " GROUP BY ts.team_id",
                new MapSqlParameterSource("teamIds", Set.copyOf(teamIds)).addValue("anchor", utc(anchor)),
                rs -> {
                    counts.put(rs.getObject("team_id", UUID.class), rs.getInt("upcoming"));
                });
        return counts;
    }

    @Override
    public List<TeamScheduleRequest> pendingAnswersOf(UUID userId) {
        return jdbc.query(
                REQUEST_IN_SHOWN_TEAM
                        + """
                 WHERE r.user_id = :userId AND r.status = 'PENDING' AND r.kind IN ('INVITE', 'RECONFIRM')
                   AND s.deleted_at IS NULL
                 ORDER BY r.created_at, r.id
                """,
                new MapSqlParameterSource("userId", userId),
                (rs, rowNum) -> request(rs));
    }

    @Override
    public List<TeamScheduleRequest> answerableInvitesOf(UUID userId, OffsetDateTime now) {
        return jdbc.query(
                REQUEST_IN_SHOWN_TEAM
                        + """
                 WHERE r.user_id = :userId AND r.kind = 'INVITE'
                   AND r.status IN ('PENDING', 'DECLINED') AND s.start_at > :now
                   AND s.deleted_at IS NULL
                 ORDER BY s.start_at, r.id
                """,
                new MapSqlParameterSource("userId", userId).addValue("now", utc(now)),
                (rs, rowNum) -> request(rs));
    }

    private static TeamScheduleRequest request(ResultSet rs) throws SQLException {
        return new TeamScheduleRequest(
                rs.getObject("id", UUID.class),
                rs.getObject("schedule_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                TeamRequestKind.valueOf(rs.getString("kind")),
                rs.getObject("occurrence_date", LocalDate.class),
                TeamRequestStatus.valueOf(rs.getString("status")),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                instantOrNull(rs, "decided_at"),
                rs.getObject("decided_by", UUID.class));
    }

    private static Instant instantOrNull(ResultSet rs, String column) throws SQLException {
        OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
        return at == null ? null : at.toInstant();
    }

    private static OffsetDateTime utc(OffsetDateTime at) {
        return at.withOffsetSameInstant(ZoneOffset.UTC);
    }

    @Override
    public boolean hasFromRoom(UUID teamId, String platform, String roomId, OffsetDateTime from, OffsetDateTime to) {
        Boolean found = jdbc.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1 FROM team_schedules ts JOIN schedules s ON s.id = ts.schedule_id
                      JOIN schedule_origins o ON o.schedule_id = s.id
                     WHERE ts.team_id = :teamId AND s.deleted_at IS NULL
                       AND LOWER(o.platform) = LOWER(:platform)
                       AND LOWER(o.room_id) = LOWER(:roomId)
                       AND s.start_at BETWEEN :from AND :to)
                """,
                new MapSqlParameterSource()
                        .addValue("teamId", teamId)
                        .addValue("platform", platform)
                        .addValue("roomId", roomId)
                        .addValue("from", from)
                        .addValue("to", to),
                Boolean.class);
        return Boolean.TRUE.equals(found);
    }
}
