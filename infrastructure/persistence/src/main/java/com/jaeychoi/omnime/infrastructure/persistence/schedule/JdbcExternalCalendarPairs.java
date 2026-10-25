package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 기기 캘린더(아이폰) 짝을 SQL로 읽고 푼다. 짝은 {@code calendar_event_links}(기기 연결의 이어진 이음)에 있다. 잠긴 칸(제목·설명)을
 * 풀 일이 없고 짝과 참여자 수만 보므로 엔티티를 거치지 않는다 — 수천 건을 엔티티로 올리면 행마다 복호화가 따라온다.
 *
 * <p>짝을 붙이거나 풀면 일정의 {@code version}과 고친 때를 올린다 — 한 건 수정으로 짝을 적는 것과 같다(지금까지와 같음).
 *
 * <p>CALENDAR-TABLES-LEGACY: 옛 schedules.external_calendar_* 칸은 이음을 쓰면 트리거가 맞춘다(V20261026_0727).
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcExternalCalendarPairs implements ExternalCalendarPairs {

    /** 한 문장에 싣는 id 수. Postgres의 바인드 변수 상한(32,767)에 한참 못 미치게 끊는다. */
    private static final int DELETE_CHUNK = 1000;

    /** 그 사람·제공자의 기기 이음과 그 일정. */
    private static final String PAIRED =
            """
              FROM calendar_event_links l
              JOIN calendar_connections c ON c.id = l.connection_id
              JOIN schedules s ON s.id = l.schedule_id
             WHERE c.user_id = :userId AND c.provider_key = :provider AND c.reader = 'DEVICE' AND l.state = 'LINKED'
               AND s.user_id = :userId
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    /** 커서가 없는 첫 장은 조건을 빼서 읽는다. 비어 있는 uuid 파라미터는 Postgres가 타입을 정하지 못한다. */
    @Override
    public List<Pair> page(UUID userId, String provider, Optional<UUID> after, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("provider", provider)
                .addValue("limit", limit);
        after.ifPresent(id -> params.addValue("after", id));
        return jdbc.query(
                "SELECT s.id, l.external_event_id, l.origin = 'IMPORTED' AS imported,"
                        + " EXISTS (SELECT 1 FROM schedule_members m WHERE m.schedule_id = s.id) AS shared"
                        + PAIRED
                        + (after.isPresent() ? " AND s.id > :after" : "")
                        + " ORDER BY s.id LIMIT :limit",
                params,
                (rs, row) -> new Pair(
                        rs.getObject("id", UUID.class),
                        rs.getString("external_event_id"),
                        rs.getBoolean("imported"),
                        rs.getBoolean("shared")));
    }

    /**
     * 짝지어진 일정과 이음을 먼저 잠그고 읽는다. 잠그지 않으면 그 사이 다른 기기의 수정이 짝을 새로 붙이거나 바꿔, 센 것과 지운 것과
     * 푼 것이 서로 어긋난다 — 응답의 {@code pairedScheduleIds}에 없는 짝이 남으면 끈 기기가 그 사본을 이 계정 것으로 알아보지
     * 못한다.
     *
     * <p>지우기는 한 건 삭제와 같은 문장이다({@code DELETE FROM schedules}). 딸린 표는 전부 {@code ON DELETE CASCADE}라
     * 알림·하위 작업·체크·완료 기록·회차 예외·함께하는 사람·공유 링크·의미 벡터·이음이 함께 사라진다.
     */
    @Override
    public Release release(UUID userId, String provider, Collection<UUID> importedScheduleIds) {
        return transactions.execute(status -> {
            MapSqlParameterSource params =
                    new MapSqlParameterSource().addValue("userId", userId).addValue("provider", provider);
            List<Paired> paired = jdbc.query(
                    "SELECT s.id, l.origin = 'IMPORTED' AS imported, s.source,"
                            + " EXISTS (SELECT 1 FROM schedule_members m WHERE m.schedule_id = s.id) AS shared"
                            + PAIRED
                            + " ORDER BY s.id FOR UPDATE OF s, l",
                    params,
                    (rs, row) -> new Paired(
                            rs.getObject("id", UUID.class),
                            rs.getBoolean("imported"),
                            ScheduleSource.IMPORTED.name().equals(rs.getString("source")),
                            rs.getBoolean("shared")));

            Set<UUID> listed = Set.copyOf(importedScheduleIds);
            List<Paired> doomed = paired.stream()
                    .filter(pair -> !pair.readOnly() && (pair.imported() || listed.contains(pair.id())))
                    .toList();
            int deleted = delete(userId, doomed.stream().map(Paired::id).toList());
            int unpaired = jdbc.update(
                    """
                    UPDATE schedules SET version = version + 1, updated_at = NOW()
                     WHERE user_id = :userId
                       AND id IN (SELECT l.schedule_id FROM calendar_event_links l
                                    JOIN calendar_connections c ON c.id = l.connection_id
                                   WHERE c.user_id = :userId AND c.provider_key = :provider AND c.reader = 'DEVICE'
                                     AND l.state = 'LINKED')
                    """,
                    params);
            jdbc.update(
                    """
                    DELETE FROM calendar_event_links l USING calendar_connections c
                     WHERE l.connection_id = c.id AND c.user_id = :userId AND c.provider_key = :provider
                       AND c.reader = 'DEVICE' AND l.state = 'LINKED'
                    """,
                    params);

            return new Release(
                    deleted,
                    (int) doomed.stream().filter(Paired::shared).count(),
                    unpaired,
                    paired.stream().map(Paired::id).toList());
        });
    }

    /**
     * 읽기 둘(내 개인 일정, 그 바깥 일정들을 지금 가진 일정)과 일정마다 짝 쓰기. 버전은 견주지 않고 올리기만 한다 — 짝만 적는 일이라
     * 그 사이 다른 칸을 고친 수정을 덮지 않는다. 같은 짝이면 바꾸지도 올리지도 않는다. 방향(가져온 사본인가)은 그 일정이 가진 것을
     * 지킨다.
     */
    @Override
    public List<PairWrite> pairOwned(UUID userId, List<PairRequest> pairs) {
        List<PairRequest> present =
                pairs.stream().filter(pair -> pair.link().isPresent()).toList();
        if (present.isEmpty()) {
            return pairs.stream().map(pair -> PairWrite.NOT_OWNED).toList();
        }
        return transactions.execute(status -> {
            // 내 일정마다 모임 일정인지. 모임 일정은 여기서 적지 않지만 그 짝도 내 이음이라 같은 유일 제약에 걸린다.
            Map<UUID, Boolean> mine = new HashMap<>();
            jdbc.query(
                    """
                    SELECT id, team_id IS NOT NULL AS team FROM schedules
                     WHERE user_id = :userId AND id IN (:ids)
                    """,
                    new MapSqlParameterSource()
                            .addValue("userId", userId)
                            .addValue(
                                    "ids",
                                    present.stream()
                                            .map(PairRequest::scheduleId)
                                            .collect(Collectors.toSet())),
                    rs -> {
                        mine.put(rs.getObject("id", UUID.class), rs.getBoolean("team"));
                    });
            DevicePairSql sql = new DevicePairSql(jdbc);
            Map<List<String>, UUID> holders = new HashMap<>();
            sql.holdersOf(
                            userId,
                            present.stream().map(pair -> pair.link().eventId()).collect(Collectors.toSet()))
                    .forEach(holder -> holders.put(List.of(holder.provider(), holder.eventId()), holder.scheduleId()));

            List<PairWrite> written = new ArrayList<>(pairs.size());
            Map<UUID, PairRequest> writes = new LinkedHashMap<>();
            for (PairRequest pair : pairs) {
                Boolean team = pair.link().isPresent() ? mine.get(pair.scheduleId()) : null;
                if (team == null) {
                    written.add(PairWrite.NOT_OWNED);
                    continue;
                }
                List<String> event = List.of(pair.link().provider(), pair.link().eventId());
                UUID holder = holders.putIfAbsent(event, pair.scheduleId());
                if (holder != null && !holder.equals(pair.scheduleId())) {
                    written.add(PairWrite.TAKEN);
                    continue;
                }
                if (team) {
                    // 한 건 수정으로 간다. 짝은 위에서 잡아 두었다 — 뒤 항목이 같은 짝을 가져가 그 수정이 부딪히지 않게.
                    written.add(PairWrite.NOT_OWNED);
                    continue;
                }
                writes.remove(pair.scheduleId());
                writes.put(pair.scheduleId(), pair);
                written.add(PairWrite.PAIRED);
            }
            writes.forEach((scheduleId, pair) -> {
                ExternalCalendarLink link = new ExternalCalendarLink(
                        pair.link().provider(), pair.link().eventId(), sql.imported(scheduleId));
                if (sql.sync(scheduleId, userId, link)) {
                    jdbc.update(
                            "UPDATE schedules SET version = version + 1, updated_at = NOW() WHERE id = :id AND user_id = :userId",
                            new MapSqlParameterSource()
                                    .addValue("id", scheduleId)
                                    .addValue("userId", userId));
                }
            });
            return written;
        });
    }

    private int delete(UUID userId, List<UUID> ids) {
        int deleted = 0;
        for (int from = 0; from < ids.size(); from += DELETE_CHUNK) {
            deleted += jdbc.update(
                    "DELETE FROM schedules WHERE user_id = :userId AND id IN (:ids)",
                    new MapSqlParameterSource()
                            .addValue("userId", userId)
                            .addValue("ids", ids.subList(from, Math.min(from + DELETE_CHUNK, ids.size()))));
        }
        return deleted;
    }

    private record Paired(UUID id, boolean imported, boolean readOnly, boolean shared) {}
}
