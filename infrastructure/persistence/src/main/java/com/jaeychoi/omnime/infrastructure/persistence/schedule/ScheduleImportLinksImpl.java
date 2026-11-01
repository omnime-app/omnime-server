package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * {@link ScheduleImportLinks}. 저장소 조각이라 일정 저장과 같은 트랜잭션에서 돈다({@link ScheduleDevicePairsImpl}와 같은 자리). JDBC
 * 문장이라 부르는 쪽이 일정 행을 먼저 내보낸다 — 이음이 그 행을 외래 키로 가리킨다.
 */
class ScheduleImportLinksImpl implements ScheduleImportLinks {

    private final NamedParameterJdbcTemplate jdbc;

    ScheduleImportLinksImpl(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 같은 원본 이벤트의 이음이 이미 있으면(건너뛰었던 예약, 지운 일정을 가리키던 이음) 이 일정으로 옮겨 이어진 행으로 바꾼다. 버전은
     * 동기화가 회차 끝에 적는다 — 비워 두면 다음 회차가 바뀐 것으로 보고 한 번 더 맞춘다.
     */
    @Override
    public void linkImported(UUID scheduleId, UUID userId, ScheduleOrigin origin) {
        jdbc.update(
                """
                INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_calendar_id, external_event_id,
                                                  origin, state, last_synced_at)
                SELECT :id, c.id, :scheduleId, :calendarId, :eventId, 'IMPORTED', 'LINKED', NOW()
                  FROM calendar_connections c
                 WHERE c.user_id = :userId AND c.provider_key = :provider AND c.reader = 'SERVER'
                ON CONFLICT (connection_id, external_event_id) DO UPDATE SET
                    schedule_id          = EXCLUDED.schedule_id,
                    external_calendar_id = EXCLUDED.external_calendar_id,
                    state                = 'LINKED',
                    updated_at           = NOW()
                """,
                new MapSqlParameterSource()
                        .addValue("id", UuidV7.generate())
                        .addValue("scheduleId", scheduleId)
                        .addValue("userId", userId)
                        .addValue("provider", origin.platform())
                        .addValue("calendarId", origin.roomId())
                        .addValue("eventId", origin.externalMessageId()));
    }

    @Override
    public Optional<UUID> findImportedScheduleId(UUID userId, String provider, String externalEventId) {
        return jdbc
                .queryForList(
                        """
                        SELECT l.schedule_id FROM calendar_event_links l
                          JOIN calendar_connections c ON c.id = l.connection_id
                          JOIN schedules s ON s.id = l.schedule_id
                         WHERE c.user_id = :userId AND c.provider_key = :provider AND c.reader = 'SERVER'
                           AND l.state = 'LINKED' AND l.external_event_id = :eventId
                           AND s.user_id = :userId AND s.deleted_at IS NULL
                           AND EXISTS (SELECT 1 FROM schedule_origins o WHERE o.schedule_id = s.id AND o.kind = 'CALENDAR_SERVER')
                        """,
                        new MapSqlParameterSource()
                                .addValue("userId", userId)
                                .addValue("provider", provider)
                                .addValue("eventId", externalEventId),
                        UUID.class)
                .stream()
                .findFirst();
    }

    @Override
    public List<UUID> findImportedScheduleIds(UUID userId, String provider) {
        return jdbc.queryForList(
                """
                SELECT s.id FROM schedules s
                 WHERE s.user_id = :userId AND s.deleted_at IS NULL
                   AND EXISTS (SELECT 1 FROM schedule_origins o WHERE o.schedule_id = s.id AND o.kind = 'CALENDAR_SERVER')
                   AND (EXISTS (SELECT 1 FROM calendar_event_links l
                                  JOIN calendar_connections c ON c.id = l.connection_id
                                 WHERE l.schedule_id = s.id AND l.state = 'LINKED' AND c.reader = 'SERVER'
                                   AND c.user_id = :userId AND c.provider_key = :provider)
                        OR NOT EXISTS (SELECT 1 FROM calendar_event_links l
                                         JOIN calendar_connections c ON c.id = l.connection_id
                                        WHERE l.schedule_id = s.id AND l.state = 'LINKED' AND c.reader = 'SERVER'))
                """,
                new MapSqlParameterSource().addValue("userId", userId).addValue("provider", provider),
                UUID.class);
    }
}
