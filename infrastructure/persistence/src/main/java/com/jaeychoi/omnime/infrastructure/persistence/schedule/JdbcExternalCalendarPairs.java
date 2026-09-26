package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 외부 캘린더 짝을 SQL로 읽고 푼다. 잠긴 칸(제목·설명)을 풀 일이 없고 짝 칸과 참여자 수만 보므로 엔티티를 거치지 않는다 —
 * 수천 건을 엔티티로 올리면 행마다 복호화가 따라온다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcExternalCalendarPairs implements ExternalCalendarPairs {

    private final NamedParameterJdbcTemplate jdbc;

    /** 커서가 없는 첫 장은 조건을 빼서 읽는다. 비어 있는 uuid 파라미터는 Postgres가 타입을 정하지 못한다. */
    @Override
    public List<Pair> page(UUID userId, String provider, Optional<UUID> after, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("provider", provider)
                .addValue("limit", limit);
        after.ifPresent(id -> params.addValue("after", id));
        return jdbc.query(
                """
                SELECT s.id, s.external_calendar_event_id, s.external_calendar_imported,
                       EXISTS (SELECT 1 FROM schedule_members m WHERE m.schedule_id = s.id) AS shared
                  FROM schedules s
                 WHERE s.user_id = :userId
                   AND s.external_calendar_provider = :provider
                   AND s.external_calendar_event_id IS NOT NULL
                   %s
                 ORDER BY s.id
                 LIMIT :limit
                """
                        .formatted(after.isPresent() ? "AND s.id > :after" : ""),
                params,
                (rs, row) -> new Pair(
                        rs.getObject("id", UUID.class),
                        rs.getString("external_calendar_event_id"),
                        rs.getBoolean("external_calendar_imported"),
                        rs.getBoolean("shared")));
    }
}
