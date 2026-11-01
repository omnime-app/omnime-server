package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.MySharing;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.SharedEntry;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.SharingCursor;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.SharingSummary;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 한 사람의 공유 전부. "공유 중" = 함께하는 사람이 있거나 켜진 링크가 있는 일정 — 링크 쪽은 만든 사람(= 소유자) 색인으로, 멤버
 * 쪽은 소유자의 일정과 이어 찾는다. 공유 한도가 세는 것({@code JdbcShareLinks})과 같은 집합이다.
 *
 * <p><b>모임 일정은 공유가 아니다</b> — 함께하는 사람은 모임의 참여자라 목록·수·공유 한도 어디에도 세지 않는다
 * (모임 곁 줄 {@code team_schedules}가 없는 일정).
 *
 * <p>커서는 행 비교({@code (s.start_at, s.id) > (:startAt, :id)})다. 끝 시각이 빈 링크는 끄기 전까지 켜져 있다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcMySharing implements MySharing {

    private static final String OWNED_IDS =
            """
            SELECT l.schedule_id FROM schedule_share_links l
              JOIN schedules ls ON ls.id = l.schedule_id AND ls.deleted_at IS NULL
             WHERE l.created_by = :userId AND l.revoked_at IS NULL AND (l.expires_at IS NULL OR l.expires_at > :now)
            UNION
            SELECT m.schedule_id FROM schedule_members m
              JOIN schedules s ON s.id = m.schedule_id
             WHERE s.user_id = :userId AND NOT EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = s.id)
               AND s.deleted_at IS NULL
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    @Override
    public List<SharedEntry> owned(UUID userId, Instant now, SharingCursor after, int limit) {
        MapSqlParameterSource params = page(userId, after, limit).addValue("now", at(now));
        return jdbc.query(
                """
                SELECT s.id, s.user_id, s.start_at, 'OWNER' AS my_role,
                       (SELECT COUNT(*) FROM schedule_members m WHERE m.schedule_id = s.id) AS members,
                       (SELECT COUNT(*) FROM schedule_share_links l
                         WHERE l.schedule_id = s.id AND l.revoked_at IS NULL AND (l.expires_at IS NULL OR l.expires_at > :now)) AS links
                  FROM schedules s
                 WHERE s.id IN (%s) AND s.user_id = :userId AND s.deleted_at IS NULL
                """
                                .formatted(OWNED_IDS)
                        + after(after)
                        + " ORDER BY s.start_at, s.id LIMIT :limit",
                params,
                (rs, rowNum) -> entry(rs));
    }

    @Override
    public List<SharedEntry> received(UUID userId, SharingCursor after, int limit) {
        return jdbc.query(
                """
                SELECT s.id, s.user_id, s.start_at, me.role AS my_role,
                       (SELECT COUNT(*) FROM schedule_members m WHERE m.schedule_id = s.id) AS members,
                       0 AS links
                  FROM schedule_members me
                  JOIN schedules s ON s.id = me.schedule_id
                 WHERE me.user_id = :userId AND NOT EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = s.id)
                   AND s.deleted_at IS NULL
                """
                        + after(after)
                        + " ORDER BY s.start_at, s.id LIMIT :limit",
                page(userId, after, limit),
                (rs, rowNum) -> entry(rs));
    }

    @Override
    public SharingSummary summaryOf(UUID userId, Instant now) {
        MapSqlParameterSource params = new MapSqlParameterSource("userId", userId).addValue("now", at(now));
        return jdbc.queryForObject(
                """
                SELECT (SELECT COUNT(*) FROM (%s) owned) AS owned,
                       (SELECT COUNT(*) FROM schedule_members rm JOIN schedules rs ON rs.id = rm.schedule_id
                         WHERE rm.user_id = :userId AND rs.deleted_at IS NULL
                           AND NOT EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = rs.id)) AS received,
                       (SELECT COUNT(*) FROM schedule_share_links l JOIN schedules ls ON ls.id = l.schedule_id
                         WHERE l.created_by = :userId AND l.revoked_at IS NULL
                           AND (l.expires_at IS NULL OR l.expires_at > :now) AND ls.deleted_at IS NULL) AS links,
                       (SELECT COUNT(*) FROM schedule_members m JOIN schedules s ON s.id = m.schedule_id
                         WHERE s.user_id = :userId AND s.deleted_at IS NULL
                           AND NOT EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = s.id)) AS members
                """
                        .formatted(OWNED_IDS),
                params,
                (rs, rowNum) -> new SharingSummary(
                        rs.getInt("owned"), rs.getInt("received"), rs.getInt("links"), rs.getInt("members")));
    }

    @Override
    public int revokeAllLinksOf(UUID ownerId, Instant now) {
        return jdbc.update(
                """
                UPDATE schedule_share_links SET revoked_at = :now
                 WHERE created_by = :userId AND revoked_at IS NULL AND (expires_at IS NULL OR expires_at > :now)
                """,
                new MapSqlParameterSource("userId", ownerId).addValue("now", at(now)));
    }

    /** 지운 일정의 공유까지 지운다 — 탈퇴·차단 정리라 되살릴 일정에 남길 것이 없다. */
    @Override
    public void forget(UUID userId) {
        MapSqlParameterSource params = new MapSqlParameterSource("userId", userId);
        transactions.executeWithoutResult(status -> {
            CheckPeriodsSql.closeAllOf(jdbc, userId);
            jdbc.update("DELETE FROM schedule_share_links WHERE created_by = :userId", params);
            jdbc.update(
                    """
                    DELETE FROM schedule_members
                     WHERE schedule_id IN (SELECT m.schedule_id FROM schedule_members m
                                             JOIN schedules s ON s.id = m.schedule_id
                                            WHERE s.user_id = :userId)
                    """,
                    params);
            jdbc.update("DELETE FROM schedule_members WHERE user_id = :userId", params);
        });
    }

    private static MapSqlParameterSource page(UUID userId, SharingCursor after, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource("userId", userId).addValue("limit", limit);
        if (after != null) {
            params.addValue("afterStartAt", after.startAt()).addValue("afterId", after.id());
        }
        return params;
    }

    private static String after(SharingCursor after) {
        return after == null ? "" : " AND (s.start_at, s.id) > (:afterStartAt, :afterId)";
    }

    private static SharedEntry entry(ResultSet rs) throws SQLException {
        return new SharedEntry(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("start_at", OffsetDateTime.class),
                ScheduleRole.valueOf(rs.getString("my_role")),
                rs.getInt("members"),
                rs.getInt("links"));
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
