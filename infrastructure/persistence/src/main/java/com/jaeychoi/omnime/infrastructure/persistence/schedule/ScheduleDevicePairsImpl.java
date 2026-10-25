package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;

/**
 * {@link ScheduleDevicePairs}. 저장소 조각이라 일정 저장과 같은 트랜잭션에서 돈다({@link ScheduleBatchInserts}와 같은 자리).
 * 문장은 {@link DevicePairSql}이 든다.
 */
class ScheduleDevicePairsImpl implements ScheduleDevicePairs {

    private final DevicePairSql sql;

    ScheduleDevicePairsImpl(NamedParameterJdbcTemplate jdbc) {
        this.sql = new DevicePairSql(jdbc);
    }

    @Override
    public void syncDevicePair(UUID scheduleId, UUID userId, ExternalCalendarLink pair) {
        sql.sync(scheduleId, userId, pair);
    }

    @Override
    public Optional<UUID> findScheduleIdByDevicePair(UUID userId, String provider, String eventId) {
        return sql.scheduleIdOf(userId, provider, eventId);
    }

    @Override
    public List<UUID> findScheduleIdsByDeviceEvents(UUID userId, Collection<String> eventIds) {
        return sql.holdersOf(userId, eventIds).stream()
                .map(DevicePairSql.Holder::scheduleId)
                .distinct()
                .toList();
    }
}
