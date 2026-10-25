package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 서버가 읽는 캘린더(네이버 예약)의 이음. {@code calendar_event_links}에서 그 사람·제공자의 서버 연결에 매달린 이어진
 * (LINKED) 행이다. 기기 연동(아이폰)의 이음은 일정의 짝이 맡아 여기서 보지도 쓰지도 않는다 — 끄기가 이 포트로 "그 제공자의
 * 이음을 버린다"고 해도 아이폰 짝은 남는다(지금까지와 같다).
 *
 * <p>서버 연결이 없으면(연결을 끊는 도중 돌던 동기화) 쓰지 않고 지나간다. 끊는 쪽이 이미 일정과 이음을 치웠다.
 *
 * <p>{@code connectionId}(OAuth 연결)와 {@code remoteUpdatedAt}은 담지 않는다 — 쓰는 제공자가 없어 늘 비어 있었다.
 *
 * <p>쓰기는 트랜잭션 하나 안에서 끝난다. 나뉘면 동기화가 올린 묶음의 절반만 반영된 상태가 남는다.
 *
 * <p>CALENDAR-TABLES-LEGACY: 옛 calendar_sync_links는 트리거가 맞춘다(V20261026_0727). B에서 그 트리거와 함께 지운다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcCalendarEventLinkRepository implements CalendarSyncLinkRepository {

    private static final String SERVER_CONNECTION =
            "SELECT id FROM calendar_connections WHERE user_id = :userId AND provider_key = :providerKey"
                    + " AND reader = 'SERVER'";

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    @Override
    public List<CalendarSyncLink> findAllByUserIdAndProviderKey(UUID userId, String providerKey) {
        return jdbc.query(
                """
                SELECT l.id, c.user_id, c.provider_key, l.external_calendar_id, l.external_event_id, l.schedule_id,
                       l.remote_version, l.last_synced_at
                  FROM calendar_event_links l
                  JOIN calendar_connections c ON c.id = l.connection_id
                 WHERE c.user_id = :userId AND c.provider_key = :providerKey AND c.reader = 'SERVER'
                   AND l.state = 'LINKED'
                 ORDER BY l.external_event_id
                """,
                new MapSqlParameterSource().addValue("userId", userId).addValue("providerKey", providerKey),
                (rs, row) -> toLink(rs));
    }

    /**
     * 한 문장씩 보낸다. 같은 묶음에 같은 바깥 일정이 두 번 들어오면 마지막 값이 남는다. 판정은
     * {@code (connection_id, external_event_id)} 유일 제약이 하고, 이미 있는 이음은 id를 지킨다. 건너뛰었던 예약이
     * 이어지면 그 행이 이어진 행으로 바뀐다.
     */
    @Override
    public void upsertAll(Collection<CalendarSyncLink> incoming) {
        if (incoming.isEmpty()) {
            return;
        }
        transactions.executeWithoutResult(status -> incoming.forEach(link -> jdbc.update(
                """
                INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_calendar_id,
                                                  external_event_id, origin, state, remote_version, last_synced_at)
                SELECT :id, c.id, :scheduleId, :externalCalendarId, :externalEventId, 'IMPORTED', 'LINKED',
                       :remoteVersion, :lastSyncedAt
                  FROM calendar_connections c
                 WHERE c.user_id = :userId AND c.provider_key = :providerKey AND c.reader = 'SERVER'
                ON CONFLICT (connection_id, external_event_id) DO UPDATE SET
                    schedule_id          = EXCLUDED.schedule_id,
                    external_calendar_id = EXCLUDED.external_calendar_id,
                    state                = 'LINKED',
                    remote_version       = EXCLUDED.remote_version,
                    last_synced_at       = EXCLUDED.last_synced_at,
                    updated_at           = NOW()
                """,
                new MapSqlParameterSource()
                        .addValue("id", link.id())
                        .addValue("userId", link.userId())
                        .addValue("providerKey", link.providerKey())
                        .addValue("scheduleId", link.scheduleId())
                        .addValue("externalCalendarId", link.externalCalendarId())
                        .addValue("externalEventId", link.externalEventId())
                        .addValue("remoteVersion", link.remoteVersion())
                        .addValue("lastSyncedAt", Timestamp.from(link.lastSyncedAt())))));
    }

    /** 남의 이음과 없는 id는 조용히 지나간다. */
    @Override
    public void deleteAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return;
        }
        transactions.executeWithoutResult(status -> jdbc.update(
                """
                DELETE FROM calendar_event_links l USING calendar_connections c
                 WHERE l.connection_id = c.id AND c.user_id = :userId AND c.reader = 'SERVER'
                   AND l.state = 'LINKED' AND l.id IN (:ids)
                """,
                new MapSqlParameterSource().addValue("userId", userId).addValue("ids", ids)));
    }

    /**
     * 그 제공자의 이음을 버린다(끄기·연결 끊기).
     *
     * <p>CALENDAR-TABLES-LEGACY: 옛 calendar_sync_links에 새 표와 짝이 없는 행이 남아 있어도(옛 경로로 들어온 것) 함께
     * 지운다 — 지금까지 이 호출이 그 표를 사람·제공자 단위로 비웠다. B에서 옛 표와 함께 지운다.
     */
    @Override
    public void deleteAllByUserIdAndProviderKey(UUID userId, String providerKey) {
        MapSqlParameterSource owner =
                new MapSqlParameterSource().addValue("userId", userId).addValue("providerKey", providerKey);
        transactions.executeWithoutResult(status -> {
            jdbc.update(
                    "DELETE FROM calendar_event_links WHERE state = 'LINKED' AND connection_id IN (" + SERVER_CONNECTION
                            + ")",
                    owner);
            jdbc.update(
                    "DELETE FROM calendar_sync_links WHERE user_id = :userId AND provider_key = :providerKey", owner);
        });
    }

    /**
     * 탈퇴 정리. 그 사람의 이음을 통째로 버린다.
     *
     * <p>CALENDAR-TABLES-LEGACY: 옛 calendar_sync_links에 남은 그 사람의 행도 함께 지운다 — 탈퇴는 살아 있는 장치를 하나도
     * 남기지 않는다. B에서 옛 표와 함께 지운다.
     */
    @Override
    public void deleteAllByUserId(UUID userId) {
        MapSqlParameterSource owner = new MapSqlParameterSource("userId", userId);
        transactions.executeWithoutResult(status -> {
            jdbc.update(
                    """
                    DELETE FROM calendar_event_links l USING calendar_connections c
                     WHERE l.connection_id = c.id AND c.user_id = :userId AND c.reader = 'SERVER' AND l.state = 'LINKED'
                    """,
                    owner);
            jdbc.update("DELETE FROM calendar_sync_links WHERE user_id = :userId", owner);
        });
    }

    private static CalendarSyncLink toLink(ResultSet rs) throws SQLException {
        return new CalendarSyncLink(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("provider_key"),
                null,
                rs.getString("external_calendar_id"),
                rs.getString("external_event_id"),
                rs.getObject("schedule_id", UUID.class),
                rs.getString("remote_version"),
                null,
                rs.getTimestamp("last_synced_at").toInstant());
    }
}
