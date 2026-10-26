package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarSyncState;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarSyncStateRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 끄기 세대. 올리기가 {@code ON CONFLICT … DO UPDATE … RETURNING} 한 문장이라 엔티티를 두지 않는다 — 읽고 고쳐 쓰면 두 기기가
 * 동시에 끌 때 같은 세대를 적는다.
 *
 * <p>세대는 그 사람의 그 제공자 연결({@code calendar_connections}) 행에 있다. 연결 행이 없으면 끌 때 기기 연동으로 만든다 —
 * 짝이나 비밀값이 먼저 만들었으면 그 행을 쓴다. 한 번도 끈 적 없으면(세대 0) 없는 것으로 답한다.
 *
 * <p>CALENDAR-TABLES-LEGACY: 옛 calendar_sync_states는 트리거가 맞춘다(V20261026_0727). B에서 그 트리거와 함께 지운다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcCalendarSyncStateRepository implements CalendarSyncStateRepository {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Optional<CalendarSyncState> find(UUID userId, String providerKey) {
        return jdbc
                .query(
                        """
                        SELECT user_id, provider_key, generation, disconnected_at
                          FROM calendar_connections
                         WHERE user_id = :userId AND provider_key = :providerKey
                           AND (generation <> 0 OR disconnected_at IS NOT NULL)
                        """,
                        new MapSqlParameterSource().addValue("userId", userId).addValue("providerKey", providerKey),
                        (rs, row) -> toState(rs))
                .stream()
                .findFirst();
    }

    @Override
    public CalendarSyncState advance(UUID userId, String providerKey, Instant disconnectedAt) {
        return jdbc.queryForObject(
                """
                INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, connected_at, generation,
                                                  disconnected_at)
                VALUES (:id, :userId, :providerKey, 'DEVICE', 'TWO_WAY', NOW(), 1, :disconnectedAt)
                ON CONFLICT (user_id, provider_key) DO UPDATE
                   SET generation = calendar_connections.generation + 1,
                       disconnected_at = EXCLUDED.disconnected_at,
                       updated_at = NOW()
                RETURNING user_id, provider_key, generation, disconnected_at
                """,
                new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("userId", userId)
                        .addValue("providerKey", providerKey)
                        .addValue("disconnectedAt", disconnectedAt.atOffset(ZoneOffset.UTC)),
                (rs, row) -> toState(rs));
    }

    private static CalendarSyncState toState(ResultSet rs) throws SQLException {
        OffsetDateTime disconnectedAt = rs.getObject("disconnected_at", OffsetDateTime.class);
        return new CalendarSyncState(
                rs.getObject("user_id", UUID.class),
                rs.getString("provider_key"),
                rs.getLong("generation"),
                disconnectedAt == null ? null : disconnectedAt.toInstant());
    }
}
