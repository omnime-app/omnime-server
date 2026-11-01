package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollDateMode;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;
import com.jaeychoi.omnime.infrastructure.persistence.team.VisibleTeams;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 시간 투표 저장소. SQL로 쓴다 — 잠금이 {@code SELECT … FOR UPDATE} 하나이고, 답 하나가 칸 수백 줄을 지우고 다시 넣는다. 모임
 * 저장소({@code JdbcTeams})와 같은 방식이다.
 *
 * <p>이름·장소·메모는 사용자가 쓴 글이라 잠가 둔다(일정의 {@code *_enc}와 같다). 날짜는 {@code DATE}, 가능한 시간은 {@code TIME},
 * 칸의 시작은 {@code TIMESTAMPTZ}다 — 투표 시간대로 읽는 일은 도메인이 한다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcTimePolls implements TimePolls {

    /**
     * 보이지 않는 모임(지움 표시·운영자 숨김)의 투표는 앱 쪽에서 없는 투표다 — 모임 저장소가 그 모임을 없는 모임으로 읽는 것과 같다
     * ({@link VisibleTeams}). 지운 모임의 투표는 전에는 모임과 함께 사라졌다.
     */
    private static final String NOT_IN_HIDDEN_TEAM =
            " AND EXISTS (SELECT 1 FROM teams t WHERE t.id = p.team_id AND " + VisibleTeams.visible("t") + ")";

    /**
     * 정한 일정을 지운 투표는 없는 투표다 — 지우기가 진짜 삭제였을 때 CASCADE로 함께 사라지던 것과 같게. 일정을 되살리면 돌아온다.
     * 목록은 정한 투표를 싣지 않아 id로 읽는 자리만 거른다.
     */
    private static final String NOT_DECIDED_INTO_DELETED =
            " AND NOT EXISTS (SELECT 1 FROM schedules s WHERE s.id = p.schedule_id AND s.deleted_at IS NOT NULL)";

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final DataCipher cipher;

    @Override
    public void create(TimePoll poll, List<TimePollMember> members) {
        transactions.executeWithoutResult(status -> {
            jdbc.update(
                    """
                    INSERT INTO team_time_polls (
                        id, team_id, created_by, title_enc, category_type, audience, apply_open, unit, date_mode,
                        range_start, range_end, window_start, window_end, duration_minutes, duration_days, timezone,
                        deadline_at, location_enc, notes_enc, status, close_reason, closed_at, created_at, updated_at)
                    VALUES (
                        :id, :teamId, :createdBy, :title, :categoryType, :audience, :applyOpen, :unit, :dateMode,
                        :rangeStart, :rangeEnd, :windowStart, :windowEnd, :durationMinutes, :durationDays, :timezone,
                        :deadlineAt, :location, :notes, :status, :closeReason, :closedAt, :createdAt, :updatedAt)
                    """,
                    new MapSqlParameterSource("id", poll.id())
                            .addValue("teamId", poll.teamId())
                            .addValue("createdBy", poll.createdBy())
                            .addValue("title", cipher.seal(poll.title()))
                            .addValue("categoryType", poll.categoryType().name())
                            .addValue("audience", poll.audience().name())
                            .addValue("applyOpen", poll.applyOpen())
                            .addValue("unit", poll.unit().name())
                            .addValue("dateMode", poll.dateMode().name())
                            .addValue("rangeStart", poll.rangeStart())
                            .addValue("rangeEnd", poll.rangeEnd())
                            .addValue("windowStart", poll.windowStart())
                            .addValue("windowEnd", poll.windowEnd())
                            .addValue("durationMinutes", poll.durationMinutes())
                            .addValue("durationDays", poll.durationDays())
                            .addValue("timezone", poll.timezone().getId())
                            .addValue("deadlineAt", at(poll.deadlineAt()))
                            .addValue("location", cipher.seal(poll.location()))
                            .addValue("notes", cipher.seal(poll.notes()))
                            .addValue("status", poll.status().name())
                            .addValue(
                                    "closeReason",
                                    poll.closeReason() == null
                                            ? null
                                            : poll.closeReason().name())
                            .addValue("closedAt", atOrNull(poll.closedAt()))
                            .addValue("createdAt", at(poll.createdAt()))
                            .addValue("updatedAt", at(poll.updatedAt())));
            jdbc.batchUpdate(
                    "INSERT INTO team_time_poll_dates (poll_id, day) VALUES (:pollId, :day)",
                    poll.dates().stream()
                            .map(day -> (SqlParameterSource)
                                    new MapSqlParameterSource("pollId", poll.id()).addValue("day", day))
                            .toArray(SqlParameterSource[]::new));
            jdbc.batchUpdate(
                    "INSERT INTO team_time_poll_reminders (poll_id, minutes_before) VALUES (:pollId, :minutes)",
                    poll.reminderMinutesBeforeList().stream()
                            .map(minutes -> (SqlParameterSource)
                                    new MapSqlParameterSource("pollId", poll.id()).addValue("minutes", minutes))
                            .toArray(SqlParameterSource[]::new));
            jdbc.batchUpdate(
                    """
                    INSERT INTO team_time_poll_members (poll_id, user_id, joined_via, answer, answered_at)
                    VALUES (:pollId, :userId, :joinedVia, :answer, :answeredAt)
                    """,
                    members.stream()
                            .map(member -> (SqlParameterSource) new MapSqlParameterSource("pollId", poll.id())
                                    .addValue("userId", member.userId())
                                    .addValue("joinedVia", member.joinedVia().name())
                                    .addValue("answer", member.answer().name())
                                    .addValue("answeredAt", atOrNull(member.answeredAt())))
                            .toArray(SqlParameterSource[]::new));
        });
    }

    @Override
    public Optional<TimePoll> find(UUID pollId) {
        return one(
                "SELECT * FROM team_time_polls p WHERE id = :id" + NOT_IN_HIDDEN_TEAM + NOT_DECIDED_INTO_DELETED,
                pollId);
    }

    @Override
    public Optional<TimePoll> lock(UUID pollId) {
        return one(
                "SELECT * FROM team_time_polls p WHERE id = :id" + NOT_IN_HIDDEN_TEAM + NOT_DECIDED_INTO_DELETED
                        + " FOR UPDATE OF p",
                pollId);
    }

    @Override
    public List<TimePollMember> membersOf(UUID pollId) {
        return membersOf(List.of(pollId)).getOrDefault(pollId, List.of());
    }

    @Override
    public Map<UUID, List<TimePollMember>> membersOf(Collection<UUID> pollIds) {
        Map<UUID, List<TimePollMember>> found = new HashMap<>();
        if (pollIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                """
                SELECT poll_id, user_id, joined_via, answer, answered_at FROM team_time_poll_members
                 WHERE poll_id IN (:ids) AND left_at IS NULL
                 ORDER BY poll_id, joined_via <> 'CREATED', user_id
                """,
                new MapSqlParameterSource("ids", pollIds),
                rs -> {
                    found.computeIfAbsent(rs.getObject("poll_id", UUID.class), id -> new ArrayList<>())
                            .add(new TimePollMember(
                                    rs.getObject("user_id", UUID.class),
                                    TimePollJoinedVia.valueOf(rs.getString("joined_via")),
                                    TimePollAnswer.valueOf(rs.getString("answer")),
                                    instant(rs, "answered_at")));
                });
        return found;
    }

    @Override
    public Map<UUID, Set<TimePollCell>> cellsOf(UUID pollId) {
        Map<UUID, Set<TimePollCell>> found = new HashMap<>();
        jdbc.query(
                """
                SELECT c.user_id, c.slot_start, c.day FROM team_time_poll_cells c
                  JOIN team_time_poll_members m ON m.poll_id = c.poll_id AND m.user_id = c.user_id AND m.left_at IS NULL
                 WHERE c.poll_id = :pollId
                 ORDER BY c.user_id, c.slot_start, c.day
                """,
                new MapSqlParameterSource("pollId", pollId),
                rs -> {
                    Instant slot = instant(rs, "slot_start");
                    TimePollCell cell = slot != null
                            ? TimePollCell.slot(slot)
                            : TimePollCell.day(rs.getObject("day", LocalDate.class));
                    found.computeIfAbsent(rs.getObject("user_id", UUID.class), id -> new LinkedHashSet<>())
                            .add(cell);
                });
        return found;
    }

    @Override
    public void answer(UUID pollId, UUID userId, TimePollAnswer answer, Set<TimePollCell> cells, Instant at) {
        transactions.executeWithoutResult(status -> {
            int updated = jdbc.update(
                    """
                    UPDATE team_time_poll_members SET answer = :answer, answered_at = :at
                     WHERE poll_id = :pollId AND user_id = :userId AND left_at IS NULL
                    """,
                    new MapSqlParameterSource("pollId", pollId)
                            .addValue("userId", userId)
                            .addValue("answer", answer.name())
                            // 답을 거두면(PENDING) 답한 때도 비운다 — 고르지 않은 사람에게는 답한 때가 없다.
                            .addValue("at", answer == TimePollAnswer.PENDING ? null : at(at)));
            if (updated == 0) {
                throw new IllegalStateException("user " + userId + " was not asked in time poll " + pollId);
            }
            jdbc.update(
                    "DELETE FROM team_time_poll_cells WHERE poll_id = :pollId AND user_id = :userId",
                    new MapSqlParameterSource("pollId", pollId).addValue("userId", userId));
            jdbc.batchUpdate(
                    """
                    INSERT INTO team_time_poll_cells (poll_id, user_id, slot_start, day)
                    VALUES (:pollId, :userId, :slotStart, :day)
                    """,
                    cells.stream()
                            .map(cell -> (SqlParameterSource) new MapSqlParameterSource("pollId", pollId)
                                    .addValue("userId", userId)
                                    .addValue("slotStart", atOrNull(cell.slotStart()))
                                    .addValue("day", cell.day()))
                            .toArray(SqlParameterSource[]::new));
        });
    }

    @Override
    public void close(UUID pollId, TimePollCloseReason reason, Instant at) {
        jdbc.update(
                """
                UPDATE team_time_polls
                   SET status = 'CLOSED', close_reason = :reason, closed_at = :at, updated_at = :at
                 WHERE id = :id AND status = 'OPEN'
                """,
                new MapSqlParameterSource("id", pollId)
                        .addValue("reason", reason.name())
                        .addValue("at", at(at)));
    }

    @Override
    public void decide(UUID pollId, UUID scheduleId, Instant at) {
        jdbc.update(
                """
                UPDATE team_time_polls
                   SET status = 'DECIDED', schedule_id = :scheduleId, decided_at = :at, updated_at = :at
                 WHERE id = :id AND status = 'CLOSED'
                """,
                new MapSqlParameterSource("id", pollId)
                        .addValue("scheduleId", scheduleId)
                        .addValue("at", at(at)));
    }

    @Override
    public void cancel(UUID pollId, Instant at) {
        jdbc.update(
                """
                UPDATE team_time_polls
                   SET status = 'CANCELED', closed_at = COALESCE(closed_at, :at), updated_at = :at
                 WHERE id = :id AND status IN ('OPEN', 'CLOSED')
                """,
                new MapSqlParameterSource("id", pollId).addValue("at", at(at)));
    }

    @Override
    public void replace(UUID pollId, Instant at) {
        jdbc.update(
                """
                UPDATE team_time_polls
                   SET status = 'CANCELED', close_reason = 'REPLACED', closed_at = COALESCE(closed_at, :at),
                       updated_at = :at
                 WHERE id = :id AND status IN ('OPEN', 'CLOSED')
                """,
                new MapSqlParameterSource("id", pollId).addValue("at", at(at)));
    }

    @Override
    public void changeDeadline(UUID pollId, Instant deadlineAt, Instant at) {
        jdbc.update(
                """
                UPDATE team_time_polls SET deadline_at = :deadline, updated_at = :at
                 WHERE id = :id AND status = 'OPEN'
                """,
                new MapSqlParameterSource("id", pollId)
                        .addValue("deadline", at(deadlineAt))
                        .addValue("at", at(at)));
    }

    @Override
    public void remind(UUID pollId, Instant at) {
        jdbc.update(
                """
                UPDATE team_time_polls SET reminded_at = :at, updated_at = :at
                 WHERE id = :id AND status = 'OPEN'
                """,
                new MapSqlParameterSource("id", pollId).addValue("at", at(at)));
    }

    @Override
    public List<TimePoll> ofTeam(UUID teamId, UUID userId, Instant endedSince) {
        return many(
                """
                SELECT p.* FROM team_time_polls p
                  LEFT JOIN team_time_poll_members m ON m.poll_id = p.id AND m.user_id = :userId AND m.left_at IS NULL
                 WHERE p.team_id = :teamId
                   AND CASE WHEN m.user_id IS NOT NULL
                            THEN p.status IN ('OPEN', 'CLOSED')
                                 OR (p.status IN ('CANCELED', 'EXPIRED') AND p.updated_at >= :since
                                     AND p.close_reason IS DISTINCT FROM 'REPLACED')
                            ELSE p.status = 'OPEN' AND p.audience = 'SELECTED' AND p.apply_open
                       END
                 ORDER BY p.deadline_at, p.id
                """,
                new MapSqlParameterSource("teamId", teamId)
                        .addValue("userId", userId)
                        .addValue("since", at(endedSince)));
    }

    /**
     * 떠난 줄이 있으면 되살린다 — 새로 물어본 사람처럼 답과 칸을 비우고 시작한다(전에는 떠날 때 줄과 칸이 함께 지워졌다). 남은 줄이 있으면
     * 그대로 두고 거짓이다.
     */
    @Override
    public boolean addMember(UUID pollId, TimePollMember member) {
        MapSqlParameterSource params = new MapSqlParameterSource("pollId", pollId)
                .addValue("userId", member.userId())
                .addValue("joinedVia", member.joinedVia().name())
                .addValue("answer", member.answer().name())
                .addValue("answeredAt", atOrNull(member.answeredAt()));
        return Boolean.TRUE.equals(transactions.execute(status -> {
            boolean revived = jdbc.update(
                            """
                            UPDATE team_time_poll_members
                               SET joined_via = :joinedVia, answer = :answer, answered_at = :answeredAt, left_at = NULL
                             WHERE poll_id = :pollId AND user_id = :userId AND left_at IS NOT NULL
                            """,
                            params)
                    > 0;
            if (revived) {
                jdbc.update("DELETE FROM team_time_poll_cells WHERE poll_id = :pollId AND user_id = :userId", params);
                return true;
            }
            return jdbc.update(
                            """
                            INSERT INTO team_time_poll_members (poll_id, user_id, joined_via, answer, answered_at)
                            VALUES (:pollId, :userId, :joinedVia, :answer, :answeredAt)
                            ON CONFLICT (poll_id, user_id) DO NOTHING
                            """,
                            params)
                    > 0;
        }));
    }

    /** 떠난 줄로 적는다(지우지 않는다, 재설계 PR-D). 칸도 남지만 집계·보기는 남은 줄만 본다. */
    @Override
    public void removeMember(UUID pollId, UUID userId) {
        jdbc.update(
                """
                UPDATE team_time_poll_members SET left_at = NOW()
                 WHERE poll_id = :pollId AND user_id = :userId AND left_at IS NULL
                """,
                new MapSqlParameterSource("pollId", pollId).addValue("userId", userId));
    }

    @Override
    public List<TimePoll> lockLiveOfTeam(UUID teamId) {
        return many(
                """
                SELECT * FROM team_time_polls
                 WHERE team_id = :teamId AND status IN ('OPEN', 'CLOSED')
                 ORDER BY id
                 FOR UPDATE
                """,
                new MapSqlParameterSource("teamId", teamId));
    }

    @Override
    public Optional<TimePoll> lockIfFree(UUID pollId) {
        return one("SELECT * FROM team_time_polls WHERE id = :id FOR UPDATE SKIP LOCKED", pollId);
    }

    @Override
    public List<UUID> deadlinePassed(Instant now, UUID after, int limit) {
        return ids("status = 'OPEN' AND deadline_at <= :at", new MapSqlParameterSource("at", at(now)), after, limit);
    }

    @Override
    public List<UUID> nudgeDue(Instant before, UUID after, int limit) {
        return ids(
                "status = 'CLOSED' AND COALESCE(nudged_at, closed_at) <= :at",
                new MapSqlParameterSource("at", at(before)),
                after,
                limit);
    }

    /**
     * 첫 후보의 시작 = 첫 날(기간의 첫날 또는 고른 날 중 가장 이른 날) + 가능한 시간 시작(하루 종일이면 0시)을 투표 시간대로 읽은 때.
     * {@link TimePoll#firstStart()}와 같은 셈이다 — 잠근 뒤 도메인이 다시 본다.
     */
    @Override
    public List<UUID> firstStartPassed(Instant now, UUID after, int limit) {
        return ids(
                """
                status = 'CLOSED'
                AND ((COALESCE(range_start, (SELECT MIN(d.day) FROM team_time_poll_dates d WHERE d.poll_id = p.id))
                      + COALESCE(window_start, TIME '00:00')) AT TIME ZONE timezone) <= :at
                """,
                new MapSqlParameterSource("at", at(now)),
                after,
                limit);
    }

    @Override
    public void nudge(UUID pollId, Instant at) {
        jdbc.update(
                """
                UPDATE team_time_polls SET nudged_at = :at, updated_at = :at
                 WHERE id = :id AND status = 'CLOSED'
                """,
                new MapSqlParameterSource("id", pollId).addValue("at", at(at)));
    }

    @Override
    public void expire(UUID pollId, Instant at) {
        jdbc.update(
                """
                UPDATE team_time_polls SET status = 'EXPIRED', updated_at = :at
                 WHERE id = :id AND status = 'CLOSED'
                """,
                new MapSqlParameterSource("id", pollId).addValue("at", at(at)));
    }

    /** 정기 작업이 볼 투표 id — 잠그지 않는다. 줄마다 {@link #lockIfFree}로 잡는다. 운영자가 숨긴 모임의 투표는 숨긴 동안 멈춘다. */
    private List<UUID> ids(String condition, MapSqlParameterSource params, UUID after, int limit) {
        return jdbc.queryForList(
                "SELECT p.id FROM team_time_polls p WHERE " + condition
                        + NOT_IN_HIDDEN_TEAM
                        + " AND (CAST(:after AS UUID) IS NULL OR p.id > :after) ORDER BY p.id LIMIT :limit",
                params.addValue("after", after).addValue("limit", limit),
                UUID.class);
    }

    @Override
    public List<TimePoll> pendingFor(UUID userId) {
        return many(
                """
                SELECT p.* FROM team_time_polls p
                  JOIN team_time_poll_members m ON m.poll_id = p.id AND m.left_at IS NULL
                 WHERE m.user_id = :userId AND m.answer = 'PENDING' AND p.status = 'OPEN'
                 ORDER BY p.deadline_at, p.id
                """,
                new MapSqlParameterSource("userId", userId));
    }

    private Optional<TimePoll> one(String sql, UUID pollId) {
        return many(sql, new MapSqlParameterSource("id", pollId)).stream().findFirst();
    }

    /** 투표 행을 읽고, 고른 날·미리 알림을 투표마다 한 번에 붙인다. */
    private List<TimePoll> many(String sql, MapSqlParameterSource params) {
        List<Row> rows = jdbc.query(sql, params, (rs, rowNum) -> row(rs));
        if (rows.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = rows.stream().map(Row::id).toList();
        Map<UUID, List<LocalDate>> dates = new HashMap<>();
        jdbc.query(
                "SELECT poll_id, day FROM team_time_poll_dates WHERE poll_id IN (:ids) ORDER BY poll_id, day",
                new MapSqlParameterSource("ids", ids),
                rs -> {
                    dates.computeIfAbsent(rs.getObject("poll_id", UUID.class), id -> new ArrayList<>())
                            .add(rs.getObject("day", LocalDate.class));
                });
        Map<UUID, List<Integer>> reminders = new HashMap<>();
        jdbc.query(
                """
                SELECT poll_id, minutes_before FROM team_time_poll_reminders
                 WHERE poll_id IN (:ids) ORDER BY poll_id, minutes_before
                """,
                new MapSqlParameterSource("ids", ids),
                rs -> {
                    reminders
                            .computeIfAbsent(rs.getObject("poll_id", UUID.class), id -> new ArrayList<>())
                            .add(rs.getInt("minutes_before"));
                });
        Map<UUID, TimePoll> polls = new LinkedHashMap<>();
        rows.forEach(row -> polls.put(
                row.id(),
                row.toPoll(dates.getOrDefault(row.id(), List.of()), reminders.getOrDefault(row.id(), List.of()))));
        return List.copyOf(polls.values());
    }

    private Row row(ResultSet rs) throws SQLException {
        byte[] location = rs.getBytes("location_enc");
        byte[] notes = rs.getBytes("notes_enc");
        String closeReason = rs.getString("close_reason");
        return new Row(
                rs.getObject("id", UUID.class),
                rs.getObject("team_id", UUID.class),
                rs.getObject("created_by", UUID.class),
                cipher.open(rs.getBytes("title_enc")),
                TeamCategoryType.valueOf(rs.getString("category_type")),
                TeamAudience.valueOf(rs.getString("audience")),
                rs.getBoolean("apply_open"),
                TimePollUnit.valueOf(rs.getString("unit")),
                TimePollDateMode.valueOf(rs.getString("date_mode")),
                rs.getObject("range_start", LocalDate.class),
                rs.getObject("range_end", LocalDate.class),
                rs.getObject("window_start", LocalTime.class),
                rs.getObject("window_end", LocalTime.class),
                rs.getObject("duration_minutes", Integer.class),
                rs.getObject("duration_days", Integer.class),
                ZoneId.of(rs.getString("timezone")),
                instant(rs, "deadline_at"),
                location == null ? null : cipher.open(location),
                notes == null ? null : cipher.open(notes),
                TimePollStatus.valueOf(rs.getString("status")),
                closeReason == null ? null : TimePollCloseReason.valueOf(closeReason),
                instant(rs, "closed_at"),
                rs.getObject("schedule_id", UUID.class),
                instant(rs, "decided_at"),
                instant(rs, "reminded_at"),
                instant(rs, "nudged_at"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"));
    }

    /** 투표 행 하나 — 고른 날·미리 알림은 따로 읽어 붙인다. */
    private record Row(
            UUID id,
            UUID teamId,
            UUID createdBy,
            String title,
            TeamCategoryType categoryType,
            TeamAudience audience,
            boolean applyOpen,
            TimePollUnit unit,
            TimePollDateMode dateMode,
            LocalDate rangeStart,
            LocalDate rangeEnd,
            LocalTime windowStart,
            LocalTime windowEnd,
            Integer durationMinutes,
            Integer durationDays,
            ZoneId timezone,
            Instant deadlineAt,
            String location,
            String notes,
            TimePollStatus status,
            TimePollCloseReason closeReason,
            Instant closedAt,
            UUID scheduleId,
            Instant decidedAt,
            Instant remindedAt,
            Instant nudgedAt,
            Instant createdAt,
            Instant updatedAt) {

        TimePoll toPoll(List<LocalDate> dates, List<Integer> reminders) {
            return new TimePoll(
                    id,
                    teamId,
                    createdBy,
                    title,
                    categoryType,
                    audience,
                    applyOpen,
                    unit,
                    dateMode,
                    dates,
                    rangeStart,
                    rangeEnd,
                    windowStart,
                    windowEnd,
                    durationMinutes,
                    durationDays,
                    timezone,
                    deadlineAt,
                    location,
                    notes,
                    reminders,
                    status,
                    closeReason,
                    closedAt,
                    scheduleId,
                    decidedAt,
                    remindedAt,
                    nudgedAt,
                    createdAt,
                    updatedAt);
        }
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static OffsetDateTime atOrNull(Instant instant) {
        return instant == null ? null : at(instant);
    }
}
