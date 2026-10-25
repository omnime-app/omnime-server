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
 * <p>CALENDAR-TABLES-LEGACY: 끄기 세대를 calendar_sync_states에 둔다 — A2에서 새 캘린더 표로 옮기고 B에서 지운다(calendar-tables-redesign-2026-10-26).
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
                          FROM calendar_sync_states
                         WHERE user_id = :userId AND provider_key = :providerKey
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
                INSERT INTO calendar_sync_states (user_id, provider_key, generation, disconnected_at)
                VALUES (:userId, :providerKey, 1, :disconnectedAt)
                ON CONFLICT (user_id, provider_key) DO UPDATE
                   SET generation = calendar_sync_states.generation + 1,
                       disconnected_at = EXCLUDED.disconnected_at
                RETURNING user_id, provider_key, generation, disconnected_at
                """,
                new MapSqlParameterSource()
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
