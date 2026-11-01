package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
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
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.LastEdit;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 일정에 함께하는 사람. SQL로 쓴다 — 멤버 행은 일정 엔티티의 일부가 아니고({@code @Version}이 걸린 일정 행을 건드리지 않아야
 * 누가 들어오거나 체크했다고 편집 중인 사람이 충돌하지 않는다), 마지막 수정도 같은 이유로 일정 엔티티가 모르는 두 칸에
 * 직접 적는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcScheduleMembers implements ScheduleMembers {

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    /** 소유자면 OWNER, 멤버면 그 자리. 일정이 없거나 둘 다 아니면 비어 있다. */
    @Override
    public Optional<ScheduleAccess> accessOf(UUID scheduleId, UUID userId) {
        List<ScheduleAccess> found = jdbc.query(
                """
                SELECT s.user_id AS owner_id, m.role
                  FROM schedules s
                  LEFT JOIN schedule_members m ON m.schedule_id = s.id AND m.user_id = :userId
                 WHERE s.id = :scheduleId AND s.deleted_at IS NULL
                """,
                member(scheduleId, userId),
                (rs, rowNum) -> {
                    UUID ownerId = rs.getObject("owner_id", UUID.class);
                    if (ownerId.equals(userId)) {
                        return new ScheduleAccess(scheduleId, ownerId, ScheduleRole.OWNER);
                    }
                    String role = rs.getString("role");
                    return role == null ? null : new ScheduleAccess(scheduleId, ownerId, ScheduleRole.valueOf(role));
                });
        return found.stream().filter(java.util.Objects::nonNull).findFirst();
    }

    @Override
    public Optional<ScheduleMember> find(UUID scheduleId, UUID userId) {
        List<ScheduleMember> found = jdbc.query(
                "SELECT * FROM schedule_members WHERE schedule_id = :scheduleId AND user_id = :userId",
                member(scheduleId, userId),
                (rs, rowNum) -> row(rs, remindersOf(scheduleId, userId)));
        return found.stream().findFirst();
    }

    @Override
    public List<ScheduleMember> membersOf(UUID scheduleId) {
        Map<UUID, List<Integer>> reminders = new HashMap<>();
        jdbc.query(
                """
                SELECT user_id, minutes_before FROM schedule_member_reminders
                 WHERE schedule_id = :scheduleId ORDER BY minutes_before
                """,
                new MapSqlParameterSource("scheduleId", scheduleId),
                rs -> {
                    reminders
                            .computeIfAbsent(rs.getObject("user_id", UUID.class), ignored -> new ArrayList<>())
                            .add(rs.getInt("minutes_before"));
                });
        return jdbc.query(
                "SELECT * FROM schedule_members WHERE schedule_id = :scheduleId ORDER BY joined_at, user_id",
                new MapSqlParameterSource("scheduleId", scheduleId),
                (rs, rowNum) -> row(rs, reminders.getOrDefault(rs.getObject("user_id", UUID.class), List.of())));
    }

    /**
     * 알림은 멤버 행에서 들어가 읽는다. 알림 표는 {@code (schedule_id, user_id, …)} 순이라 사람으로 바로 찾으면 표를 다
     * 훑는다 — 멤버 표의 {@code (user_id, schedule_id)} 인덱스를 거친다. 지운 일정의 멤버 줄은 남아 있지만 뺀다 — 함께하는 일정이
     * 아니다.
     */
    @Override
    public List<ScheduleMember> joinedBy(UUID userId) {
        MapSqlParameterSource params = new MapSqlParameterSource("userId", userId);
        Map<UUID, List<Integer>> reminders = new HashMap<>();
        jdbc.query(
                """
                SELECT r.schedule_id, r.minutes_before
                  FROM schedule_members m
                  JOIN schedule_member_reminders r ON r.schedule_id = m.schedule_id AND r.user_id = m.user_id
                  JOIN schedules s ON s.id = m.schedule_id AND s.deleted_at IS NULL
                 WHERE m.user_id = :userId
                 ORDER BY r.minutes_before
                """,
                params,
                rs -> {
                    reminders
                            .computeIfAbsent(rs.getObject("schedule_id", UUID.class), ignored -> new ArrayList<>())
                            .add(rs.getInt("minutes_before"));
                });
        return jdbc.query(
                "SELECT m.* FROM schedule_members m JOIN schedules s ON s.id = m.schedule_id AND s.deleted_at IS NULL"
                        + " WHERE m.user_id = :userId ORDER BY m.schedule_id",
                params,
                (rs, rowNum) -> row(rs, reminders.getOrDefault(rs.getObject("schedule_id", UUID.class), List.of())));
    }

    @Override
    public Map<UUID, Integer> countsOf(Collection<UUID> scheduleIds) {
        Map<UUID, Integer> counts = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return counts;
        }
        jdbc.query(
                """
                SELECT schedule_id, COUNT(*) AS members FROM schedule_members
                 WHERE schedule_id IN (:ids) GROUP BY schedule_id
                """,
                new MapSqlParameterSource("ids", scheduleIds),
                rs -> {
                    counts.put(rs.getObject("schedule_id", UUID.class), rs.getInt("members"));
                });
        return counts;
    }

    /** 일정마다 차례를 매겨 앞의 몇 명만 — 멤버 표의 {@code (schedule_id, user_id)} 기본 키로 고른다. */
    @Override
    public Map<UUID, List<UUID>> firstMemberIdsOf(Collection<UUID> scheduleIds, int limit) {
        Map<UUID, List<UUID>> first = new HashMap<>();
        if (scheduleIds.isEmpty() || limit < 1) {
            return first;
        }
        jdbc.query(
                """
                SELECT schedule_id, user_id FROM (
                    SELECT schedule_id, user_id, joined_at,
                           ROW_NUMBER() OVER (PARTITION BY schedule_id ORDER BY joined_at, user_id) AS position
                      FROM schedule_members WHERE schedule_id IN (:ids)
                ) ranked
                 WHERE position <= :limit
                 ORDER BY schedule_id, position
                """,
                new MapSqlParameterSource("ids", scheduleIds).addValue("limit", limit),
                rs -> {
                    first.computeIfAbsent(rs.getObject("schedule_id", UUID.class), ignored -> new ArrayList<>())
                            .add(rs.getObject("user_id", UUID.class));
                });
        return first;
    }

    @Override
    public Map<UUID, String> ownerCategoryTypesOf(Collection<UUID> scheduleIds) {
        Map<UUID, String> types = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return types;
        }
        jdbc.query(
                """
                SELECT s.id,
                       -- 근무표 근무는 성격을 SHIFT로 저장하지만(재설계 PR-C) 모임 일정의 성격으로는 지금처럼 PLAIN이다 — 응답·Omni의 성격이
                       -- 바뀌지 않게(JdbcTeamScheduleRecords.team과 같다).
                       CASE WHEN ts.kind = 'SHIFT' THEN 'PLAIN' ELSE COALESCE(ts.kind, c.type) END AS type
                  FROM schedules s
                  LEFT JOIN team_schedules ts ON ts.schedule_id = s.id
                  LEFT JOIN schedule_categories c ON c.id = s.category_id
                 WHERE s.id IN (:ids) AND COALESCE(ts.kind, c.type) IS NOT NULL AND s.deleted_at IS NULL
                """,
                new MapSqlParameterSource("ids", scheduleIds),
                rs -> {
                    types.put(rs.getObject("id", UUID.class), rs.getString("type"));
                });
        return types;
    }

    @Override
    public void savePreferences(
            UUID scheduleId, UUID userId, UUID categoryId, List<Integer> reminderMinutesBeforeList) {
        transactions.executeWithoutResult(status -> {
            int updated = jdbc.update(
                    """
                    UPDATE schedule_members SET category_id = :categoryId
                     WHERE schedule_id = :scheduleId AND user_id = :userId
                    """,
                    member(scheduleId, userId).addValue("categoryId", categoryId));
            if (updated == 0) {
                return;
            }
            jdbc.update(
                    "DELETE FROM schedule_member_reminders WHERE schedule_id = :scheduleId AND user_id = :userId",
                    member(scheduleId, userId));
            List<Integer> distinct =
                    reminderMinutesBeforeList.stream().distinct().toList();
            if (!distinct.isEmpty()) {
                jdbc.batchUpdate(
                        """
                        INSERT INTO schedule_member_reminders (schedule_id, user_id, minutes_before)
                        VALUES (:scheduleId, :userId, :minutesBefore)
                        """,
                        distinct.stream()
                                .map(minutes -> (SqlParameterSource)
                                        member(scheduleId, userId).addValue("minutesBefore", minutes))
                                .toArray(SqlParameterSource[]::new));
            }
        });
    }

    /** 알림은 외래 키가 함께 지운다. */
    @Override
    public boolean remove(UUID scheduleId, UUID userId) {
        return Boolean.TRUE.equals(transactions.execute(status -> {
            CheckPeriodsSql.close(jdbc, scheduleId, userId);
            return jdbc.update(
                            "DELETE FROM schedule_members WHERE schedule_id = :scheduleId AND user_id = :userId",
                            member(scheduleId, userId))
                    > 0;
        }));
    }

    @Override
    public void copyMembers(UUID fromScheduleId, UUID toScheduleId) {
        MapSqlParameterSource params =
                new MapSqlParameterSource().addValue("from", fromScheduleId).addValue("to", toScheduleId);
        transactions.executeWithoutResult(status -> {
            jdbc.update(
                    """
                    INSERT INTO schedule_members
                        (schedule_id, user_id, role, category_id, joined_via, joined_at, hidden_fields)
                    SELECT :to, user_id, role, category_id, joined_via, joined_at, hidden_fields
                      FROM schedule_members WHERE schedule_id = :from
                    ON CONFLICT DO NOTHING
                    """,
                    params);
            jdbc.update(
                    """
                    INSERT INTO schedule_member_reminders (schedule_id, user_id, minutes_before)
                    SELECT :to, user_id, minutes_before
                      FROM schedule_member_reminders WHERE schedule_id = :from
                    ON CONFLICT DO NOTHING
                    """,
                    params);
            // 뒷부분도 같은 사람들과 함께하는 챌린지다. 열린 기간을 같은 시작으로 옮긴다.
            jdbc.update(
                    """
                    INSERT INTO schedule_member_periods (schedule_id, user_id, started_at)
                    SELECT :to, user_id, started_at
                      FROM schedule_member_periods WHERE schedule_id = :from AND ended_at IS NULL
                    ON CONFLICT DO NOTHING
                    """,
                    params);
        });
    }

    /**
     * 마지막 수정은 수정 기록의 마지막 {@code EDITED} 줄이다(재설계 PR-E — 일정의 {@code updated_by}·{@code content_updated_at}을 지웠다). 여기서는
     * 바뀐 칸을 적지 않은 {@code EDITED} 한 줄을 남긴다 — 체크·색처럼 수정 기록 목록에 남지 않는 수정도 "마지막 수정"이 되게(결정: 함께 보는 값이
     * 바뀌면 전부 수정이다). 이 줄은 목록·Omni에 보이지 않는다({@code JdbcScheduleEditHistory}). 지운 일정에는 적지 않는다.
     *
     * <p>이 줄은 (일정, 고친 사람)마다 하나다 — 있으면 때만 고친다. 함께하는 챌린지의 매일 체크마다 줄이 늘면 이 표가 가장 빨리 자란다. 마지막
     * 수정은 때 차례로 읽으므로 그대로 맞다.
     */
    @Override
    public void markEdited(UUID scheduleId, UUID userId, Instant at) {
        MapSqlParameterSource params = member(scheduleId, userId).addValue("at", at.atOffset(ZoneOffset.UTC));
        int touched = jdbc.update(
                """
                UPDATE schedule_edit_history h SET created_at = GREATEST(h.created_at, :at)
                  FROM schedules s
                 WHERE s.id = h.schedule_id AND s.deleted_at IS NULL
                   AND h.schedule_id = :scheduleId AND h.editor_id = :userId AND h.kind = 'EDITED' AND h.changes_enc IS NULL
                """,
                params);
        if (touched > 0) {
            return;
        }
        jdbc.update(
                """
                INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at)
                SELECT :id, s.id, :userId, 'EDITED', NULL, :at FROM schedules s WHERE s.id = :scheduleId AND s.deleted_at IS NULL
                """,
                params.addValue("id", UuidV7.generate()));
    }

    /**
     * 글을 쓴 사람은 소유자({@code user_id})와 수정 기록의 고친 사람이다. 근무표가 만든 근무는 따로 세지 않는다 — 모델에게 이름·시각만 가고 자유 글은
     * 가지 않는다(앱 쪽 일정 칸). 바뀐 칸 없는 {@code EDITED} 줄(마지막 수정 표시)은 보지 않는다 — 체크도 그 줄을 적어 글을 쓰지 않은 사람이
     * 걸린다. 지움 표시는 거르지 않는다(지운 일정 목록도 같은 물음을 한다).
     */
    @Override
    public Set<UUID> writtenByOthers(UUID userId, Collection<UUID> scheduleIds) {
        Set<UUID> found = new HashSet<>();
        if (scheduleIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                """
                SELECT s.id FROM schedules s
                 WHERE s.id IN (:ids)
                   AND (s.user_id <> :userId
                        OR EXISTS (SELECT 1 FROM schedule_edit_history h
                                    WHERE h.schedule_id = s.id AND h.editor_id <> :userId
                                      AND NOT (h.kind = 'EDITED' AND h.changes_enc IS NULL)))
                """,
                new MapSqlParameterSource("ids", scheduleIds).addValue("userId", userId),
                rs -> {
                    found.add(rs.getObject("id", UUID.class));
                });
        return found;
    }

    @Override
    public Optional<LastEdit> lastEditOf(UUID scheduleId) {
        return jdbc
                .query(
                        """
                        SELECT h.editor_id, h.created_at FROM schedule_edit_history h
                          JOIN schedules s ON s.id = h.schedule_id
                         WHERE h.schedule_id = :scheduleId AND h.kind = 'EDITED' AND s.deleted_at IS NULL
                         ORDER BY h.created_at DESC, h.id DESC LIMIT 1
                        """,
                        new MapSqlParameterSource("scheduleId", scheduleId),
                        (rs, rowNum) -> new LastEdit(
                                rs.getObject("editor_id", UUID.class),
                                rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Long> versionOf(UUID scheduleId) {
        return jdbc
                .queryForList(
                        "SELECT version FROM schedules WHERE id = :scheduleId AND deleted_at IS NULL",
                        new MapSqlParameterSource("scheduleId", scheduleId),
                        Long.class)
                .stream()
                .findFirst();
    }

    /** 익명화된 사람(탈퇴 뒤 30일)은 뺀다 — 이름 자리에 "withdrawn-…"을 그리지 않게. */
    @Override
    public Map<UUID, String> nicknamesOf(Collection<UUID> userIds) {
        Map<UUID, String> names = new HashMap<>();
        if (userIds.isEmpty()) {
            return names;
        }
        jdbc.query(
                "SELECT id, nickname FROM users WHERE id IN (:ids) AND anonymized_at IS NULL",
                new MapSqlParameterSource("ids", userIds),
                rs -> {
                    names.put(rs.getObject("id", UUID.class), rs.getString("nickname"));
                });
        return names;
    }

    private List<Integer> remindersOf(UUID scheduleId, UUID userId) {
        return jdbc.queryForList(
                """
                SELECT minutes_before FROM schedule_member_reminders
                 WHERE schedule_id = :scheduleId AND user_id = :userId ORDER BY minutes_before
                """,
                member(scheduleId, userId),
                Integer.class);
    }

    private static ScheduleMember row(ResultSet rs, List<Integer> reminders) throws SQLException {
        return new ScheduleMember(
                rs.getObject("schedule_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                ScheduleRole.valueOf(rs.getString("role")),
                rs.getObject("category_id", UUID.class),
                reminders,
                rs.getObject("joined_at", OffsetDateTime.class).toInstant(),
                rs.getObject("joined_via", UUID.class),
                HiddenFields.parse(rs.getString("hidden_fields")));
    }

    private static MapSqlParameterSource member(UUID scheduleId, UUID userId) {
        return new MapSqlParameterSource().addValue("scheduleId", scheduleId).addValue("userId", userId);
    }
}
