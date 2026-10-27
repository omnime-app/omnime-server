package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 일정과 기기 캘린더(아이폰)의 짝을 {@code calendar_event_links}(기기 연결의 이어진 이음)에 읽고 쓰는 문장들. 일정 저장
 * ({@link ScheduleDevicePairs})과 짝 묶음·끄기({@link JdbcExternalCalendarPairs})가 같은 규칙을 쓴다.
 *
 * <p>JDBC 문장이라 영속성 컨텍스트를 내보내지 않는다 — 부르는 쪽이 일정 행을 먼저 내보낸다(이음이 그 행을 외래 키로 가리킨다).
 *
 * <p>CALENDAR-TABLES-LEGACY: 옛 schedules.external_calendar_* 칸은 이음을 쓰면 트리거가 맞춘다(V20261026_0727).
 */
final class DevicePairSql {

    private final NamedParameterJdbcTemplate jdbc;

    DevicePairSql(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 그 일정의 짝을 이것으로 맞춘다. 짝이 없으면 기기 이음을 모두 지운다. 같은 바깥 일정을 다시 적으면 이음은 그대로 두고 방향만
     * 맞춘다. 남이 가진 바깥 일정이면 유일 제약에 걸려 실패한다.
     *
     * @return 이음이 바뀌었는가(새로 붙었거나, 다른 바깥 일정으로 옮겼거나, 풀렸거나, 방향이 바뀌었다)
     */
    boolean sync(UUID scheduleId, UUID userId, ExternalCalendarLink pair) {
        MapSqlParameterSource params = new MapSqlParameterSource("scheduleId", scheduleId);
        if (!pair.isPresent()) {
            return jdbc.update(
                            """
                            DELETE FROM calendar_event_links l USING calendar_connections c
                             WHERE l.connection_id = c.id AND c.reader = 'DEVICE' AND l.schedule_id = :scheduleId
                            """,
                            params)
                    > 0;
        }
        params.addValue("connection", connection(userId, pair.provider()))
                .addValue("eventId", pair.eventId())
                .addValue("origin", pair.imported() ? "IMPORTED" : "EXPORTED")
                .addValue("id", UuidV7.generate());
        // 동기화가 지운 일정에 남은 같은 바깥 일정의 이음은 이 일정으로 옮겨 온다 — 살아 있는 일정이 그 바깥 일정을 가진다.
        jdbc.update(
                """
                DELETE FROM calendar_event_links l USING schedules s
                 WHERE l.schedule_id = s.id AND s.deleted_at IS NOT NULL
                   AND l.connection_id = :connection AND l.external_event_id = :eventId
                """,
                params);
        int dropped = jdbc.update(
                """
                DELETE FROM calendar_event_links l USING calendar_connections c
                 WHERE l.connection_id = c.id AND c.reader = 'DEVICE' AND l.schedule_id = :scheduleId
                   AND (l.connection_id <> :connection OR l.external_event_id <> :eventId)
                """,
                params);
        int written = jdbc.update(
                """
                INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_event_id, origin, state,
                                                  last_synced_at)
                VALUES (:id, :connection, :scheduleId, :eventId, :origin, 'LINKED', NOW())
                ON CONFLICT (connection_id, schedule_id) DO UPDATE
                   SET origin = EXCLUDED.origin, updated_at = NOW()
                 WHERE calendar_event_links.origin <> EXCLUDED.origin
                """,
                params);
        return dropped > 0 || written > 0;
    }

    /** 그 일정의 기기 짝이 가져온 사본의 것인가. 짝이 없으면 거짓이다. */
    boolean imported(UUID scheduleId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                """
                SELECT COALESCE(bool_or(l.origin = 'IMPORTED'), FALSE) FROM calendar_event_links l
                  JOIN calendar_connections c ON c.id = l.connection_id
                 WHERE l.schedule_id = :scheduleId AND c.reader = 'DEVICE' AND l.state = 'LINKED'
                """,
                new MapSqlParameterSource("scheduleId", scheduleId),
                Boolean.class));
    }

    Optional<UUID> scheduleIdOf(UUID userId, String provider, String eventId) {
        return jdbc
                .queryForList(
                        """
                        SELECT l.schedule_id FROM calendar_event_links l
                          JOIN calendar_connections c ON c.id = l.connection_id
                          JOIN schedules s ON s.id = l.schedule_id
                         WHERE c.user_id = :userId AND c.provider_key = :provider AND c.reader = 'DEVICE'
                           AND l.state = 'LINKED' AND l.external_event_id = :eventId AND s.user_id = :userId
                           AND s.deleted_at IS NULL
                        """,
                        new MapSqlParameterSource()
                                .addValue("userId", userId)
                                .addValue("provider", provider)
                                .addValue("eventId", eventId),
                        UUID.class)
                .stream()
                .findFirst();
    }

    /** 그 사람의 기기 짝 중 이 바깥 일정들을 가진 것. {@code [일정 id, 제공자, 바깥 일정]}. 제공자는 부르는 쪽이 견준다. */
    List<Holder> holdersOf(UUID userId, Collection<String> eventIds) {
        if (eventIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                """
                SELECT l.schedule_id, c.provider_key, l.external_event_id FROM calendar_event_links l
                  JOIN calendar_connections c ON c.id = l.connection_id
                  JOIN schedules s ON s.id = l.schedule_id
                 WHERE c.user_id = :userId AND c.reader = 'DEVICE' AND l.state = 'LINKED'
                   AND l.external_event_id IN (:eventIds) AND s.user_id = :userId AND s.deleted_at IS NULL
                """,
                new MapSqlParameterSource().addValue("userId", userId).addValue("eventIds", eventIds),
                (rs, row) -> new Holder(
                        rs.getObject("schedule_id", UUID.class),
                        rs.getString("provider_key"),
                        rs.getString("external_event_id")));
    }

    record Holder(UUID scheduleId, String provider, String eventId) {}

    /**
     * 그 사람·제공자의 기기 연결. 없으면 만든다 — 짝·끄기·비밀값 중 무엇이 먼저 와도 같은 행으로 모인다.
     *
     * @throws IllegalArgumentException 제공자 목록에 없거나 서버가 읽는 캘린더의 제공자다 — 기기 짝이 아니다
     */
    private UUID connection(UUID userId, String provider) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", UuidV7.generate())
                .addValue("userId", userId)
                .addValue("provider", provider);
        jdbc.update(
                """
                INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, connected_at)
                SELECT :id, :userId, :provider, 'DEVICE', 'TWO_WAY', NOW()
                 WHERE EXISTS (SELECT 1 FROM integration_providers WHERE provider_key = :provider)
                ON CONFLICT (user_id, provider_key) DO NOTHING
                """,
                params);
        List<Object[]> rows = jdbc.query(
                "SELECT id, reader FROM calendar_connections WHERE user_id = :userId AND provider_key = :provider",
                params,
                (rs, row) -> new Object[] {rs.getObject("id", UUID.class), rs.getString("reader")});
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Unknown calendar provider for a device pair: " + provider);
        }
        if (!"DEVICE".equals(rows.getFirst()[1])) {
            throw new IllegalArgumentException("Not a device calendar provider: " + provider);
        }
        return (UUID) rows.getFirst()[0];
    }
}
