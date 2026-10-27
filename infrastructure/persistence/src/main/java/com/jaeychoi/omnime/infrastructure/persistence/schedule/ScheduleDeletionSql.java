package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;

/**
 * 일정의 지움 표시와 되살리기 문장. 한 건 삭제({@link ScheduleSoftDeletes})·짝 끄기({@link JdbcExternalCalendarPairs})·되살리기
 * ({@link JdbcDeletedSchedules})가 같은 규칙을 쓴다.
 *
 * <p>지우면 행은 남기고 표식만 적는다 — 딸린 표의 CASCADE가 돌지 않아 멤버·공유 링크·모임 답·하위 작업이 그대로다. 캘린더 이음은
 * 푼다: 기기는 사본을 지우고, 되살리면 동기화가 다시 내보낸다(이음을 남기면 같은 바깥 일정을 다시 가져오는 새 일정이 유일 제약에
 * 걸린다). 버전과 고친 때를 올려 "방금 고친 일정"과 앱 동기화가 바뀐 것을 알게 한다.
 *
 * <p>부르는 쪽이 트랜잭션을 연다 — 표시와 이음 풀기가 함께 간다.
 */
final class ScheduleDeletionSql {

    /** 한 문장에 싣는 id 수. Postgres의 바인드 변수 상한(32,767)에 한참 못 미치게 끊는다. */
    private static final int CHUNK = 1000;

    /** 되살릴 수 있게 지운 것. {@link ScheduleDeletedVia#restorable}과 같다. */
    static final String RESTORABLE = "deleted_via IN ('APP', 'PROPOSAL')";

    private final NamedParameterJdbcTemplate jdbc;

    ScheduleDeletionSql(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 살아 있는 것만 표시한다 — 이미 지운 행은 먼저 적힌 표식이 남는다.
     *
     * @param ownerId 그 사람의 일정만 지운다. 비어 있으면 id로만 고른다(소유는 부르는 쪽이 확인했다)
     * @return 새로 지운 수
     */
    int softDelete(UUID ownerId, Collection<UUID> ids, ScheduleDeletion deletion) {
        List<UUID> all = List.copyOf(ids);
        int deleted = 0;
        for (int from = 0; from < all.size(); from += CHUNK) {
            MapSqlParameterSource params = new MapSqlParameterSource()
                    .addValue("ids", all.subList(from, Math.min(from + CHUNK, all.size())))
                    .addValue("by", deletion.by())
                    .addValue("via", deletion.via().name())
                    .addValue("ownerId", ownerId);
            List<UUID> marked = jdbc.queryForList(
                    """
                    UPDATE schedules
                       SET deleted_at = NOW(), deleted_by = CAST(:by AS uuid), deleted_via = :via,
                           version = version + 1, updated_at = NOW()
                     WHERE id IN (:ids) AND deleted_at IS NULL
                    """
                            + (ownerId == null ? "" : " AND user_id = :ownerId")
                            + " RETURNING id",
                    params,
                    UUID.class);
            if (!marked.isEmpty()) {
                jdbc.update(
                        "DELETE FROM calendar_event_links WHERE schedule_id IN (:ids)",
                        new MapSqlParameterSource("ids", marked));
            }
            deleted += marked.size();
        }
        return deleted;
    }

    /**
     * 지움 표시를 지운다. 되살릴 수 있게 지운 그 사람의 일정만이다.
     *
     * @return 되살렸거나 이미 살아 있는 그 사람의 일정이다
     */
    boolean restore(UUID ownerId, UUID scheduleId) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", scheduleId).addValue("ownerId", ownerId);
        int restored = jdbc.update(
                """
                UPDATE schedules
                   SET deleted_at = NULL, deleted_by = NULL, deleted_via = NULL,
                       version = version + 1, updated_at = NOW()
                 WHERE id = :id AND user_id = :ownerId AND deleted_at IS NOT NULL AND
                """
                        + RESTORABLE,
                params);
        return restored > 0
                || Boolean.TRUE.equals(jdbc.queryForObject(
                        "SELECT EXISTS (SELECT 1 FROM schedules WHERE id = :id AND user_id = :ownerId"
                                + " AND deleted_at IS NULL)",
                        params,
                        Boolean.class));
    }
}
