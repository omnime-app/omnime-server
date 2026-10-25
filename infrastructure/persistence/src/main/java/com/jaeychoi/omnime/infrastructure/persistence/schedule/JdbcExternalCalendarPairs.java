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

import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 외부 캘린더 짝을 SQL로 읽고 푼다. 잠긴 칸(제목·설명)을 풀 일이 없고 짝 칸과 참여자 수만 보므로 엔티티를 거치지 않는다 —
 * 수천 건을 엔티티로 올리면 행마다 복호화가 따라온다.
 *
 * <p>CALENDAR-TABLES-LEGACY: 아이폰 짝을 schedules.external_calendar_* 칸으로 읽고 쓴다 — A2에서 새 캘린더 표로 옮기고 B에서 지운다(calendar-tables-redesign-2026-10-26).
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcExternalCalendarPairs implements ExternalCalendarPairs {

    /** 한 문장에 싣는 id 수. Postgres의 바인드 변수 상한(32,767)에 한참 못 미치게 끊는다. */
    private static final int DELETE_CHUNK = 1000;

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

    /**
     * 짝지어진 행을 먼저 잠그고 읽는다. 잠그지 않으면 그 사이 다른 기기의 수정이 짝을 새로 붙이거나 바꿔, 센 것과 지운 것과 푼
     * 것이 서로 어긋난다 — 응답의 {@code pairedScheduleIds}에 없는 짝이 남으면 끈 기기가 그 사본을 이 계정 것으로 알아보지
     * 못한다.
     *
     * <p>지우기는 한 건 삭제와 같은 문장이다({@code DELETE FROM schedules}). 딸린 표는 전부 {@code ON DELETE CASCADE}라
     * 알림·하위 작업·체크·완료 기록·회차 예외·함께하는 사람·공유 링크·의미 벡터·링크가 함께 사라지고, 한 건 삭제도 그 밖의 정리를
     * 하지 않는다.
     */
    @Override
    public Release release(UUID userId, String provider, Collection<UUID> importedScheduleIds) {
        return transactions.execute(status -> {
            MapSqlParameterSource params =
                    new MapSqlParameterSource().addValue("userId", userId).addValue("provider", provider);
            List<Paired> paired = jdbc.query(
                    """
                    SELECT s.id, s.external_calendar_imported, s.source,
                           EXISTS (SELECT 1 FROM schedule_members m WHERE m.schedule_id = s.id) AS shared
                      FROM schedules s
                     WHERE s.user_id = :userId
                       AND s.external_calendar_provider = :provider
                       AND s.external_calendar_event_id IS NOT NULL
                     ORDER BY s.id
                       FOR UPDATE OF s
                    """,
                    params,
                    (rs, row) -> new Paired(
                            rs.getObject("id", UUID.class),
                            rs.getBoolean("external_calendar_imported"),
                            ScheduleSource.IMPORTED.name().equals(rs.getString("source")),
                            rs.getBoolean("shared")));

            Set<UUID> listed = Set.copyOf(importedScheduleIds);
            List<Paired> doomed = paired.stream()
                    .filter(pair -> !pair.readOnly() && (pair.imported() || listed.contains(pair.id())))
                    .toList();
            int deleted = delete(userId, doomed.stream().map(Paired::id).toList());
            int unpaired = jdbc.update(
                    """
                    UPDATE schedules
                       SET external_calendar_provider = NULL,
                           external_calendar_event_id = NULL,
                           external_calendar_imported = FALSE,
                           version = version + 1,
                           updated_at = NOW()
                     WHERE user_id = :userId
                       AND external_calendar_provider = :provider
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
     * 읽기 둘(내 개인 일정, 그 이벤트들을 지금 가진 일정)과 묶음 UPDATE 하나. 버전은 견주지 않고 올리기만 한다 — 짝 칸만 적는 문장이라
     * 그 사이 다른 칸을 고친 수정을 덮지 않는다. 같은 짝이면 바꾸지 않는 것도 문장이 한다({@code IS DISTINCT FROM}).
     */
    @Override
    public List<PairWrite> pairOwned(UUID userId, List<PairRequest> pairs) {
        List<PairRequest> present =
                pairs.stream().filter(pair -> pair.link().isPresent()).toList();
        if (present.isEmpty()) {
            return pairs.stream().map(pair -> PairWrite.NOT_OWNED).toList();
        }
        return transactions.execute(status -> {
            // 내 일정마다 모임 일정인지. 모임 일정은 여기서 적지 않지만 그 짝도 내 행에 적혀 같은 유니크 인덱스에 걸린다.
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
            Map<List<String>, UUID> holders = new HashMap<>();
            jdbc.query(
                    """
                    SELECT id, external_calendar_provider, external_calendar_event_id FROM schedules
                     WHERE user_id = :userId AND external_calendar_event_id IN (:eventIds)
                    """,
                    new MapSqlParameterSource()
                            .addValue("userId", userId)
                            .addValue(
                                    "eventIds",
                                    present.stream()
                                            .map(pair -> pair.link().eventId())
                                            .collect(Collectors.toSet())),
                    rs -> {
                        holders.put(
                                List.of(
                                        rs.getString("external_calendar_provider"),
                                        rs.getString("external_calendar_event_id")),
                                rs.getObject("id", UUID.class));
                    });

            List<PairWrite> written = new ArrayList<>(pairs.size());
            Map<UUID, MapSqlParameterSource> updates = new LinkedHashMap<>();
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
                updates.put(
                        pair.scheduleId(),
                        new MapSqlParameterSource()
                                .addValue("userId", userId)
                                .addValue("id", pair.scheduleId())
                                .addValue("provider", pair.link().provider())
                                .addValue("eventId", pair.link().eventId()));
                written.add(PairWrite.PAIRED);
            }
            if (!updates.isEmpty()) {
                jdbc.batchUpdate(
                        """
                        UPDATE schedules
                           SET external_calendar_provider = :provider,
                               external_calendar_event_id = :eventId,
                               version = version + 1,
                               updated_at = NOW()
                         WHERE id = :id
                           AND user_id = :userId
                           AND (external_calendar_provider IS DISTINCT FROM :provider
                                OR external_calendar_event_id IS DISTINCT FROM :eventId)
                        """,
                        updates.values().toArray(MapSqlParameterSource[]::new));
            }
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
