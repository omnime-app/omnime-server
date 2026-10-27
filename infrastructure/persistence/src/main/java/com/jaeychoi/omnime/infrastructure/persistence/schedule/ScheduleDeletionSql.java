package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.deletion.RestoreOutcome;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;

/**
 * 일정의 지움 표시와 되살리기 문장. 한 건 삭제({@link ScheduleSoftDeletes})·짝 끄기({@link JdbcExternalCalendarPairs})·되살리기
 * ({@link JdbcDeletedSchedules})가 같은 규칙을 쓴다.
 *
 * <p>지우면 행은 남기고 표식만 적는다 — 딸린 표의 CASCADE가 돌지 않아 멤버·공유 링크·모임 답·하위 작업이 그대로다. 버전과 고친
 * 때를 올려 "방금 고친 일정"과 앱 동기화가 바뀐 것을 알게 한다.
 *
 * <p><b>캘린더 이음은 어떻게 지웠느냐로 갈린다.</b>
 *
 * <ul>
 *   <li>사람이 지웠으면(앱·제안·모임) 푼다 — Omnime이 기본 캘린더라 지우기는 원본까지 간다(기기가 사본을 지운다). 되살리면 동기화가
 *       다시 내보낸다. 원본 지우기가 실패해 바깥 일정이 남아 있으면 다음 가져오기는 새 일정을 만든다 — 진짜 삭제였을 때와 같다
 *   <li>동기화가 지웠으면({@code SYNC}: 가져온 일정의 원본이 사라짐·동기화 끄기) 남긴다 — 다시 켜서 같은 바깥 일정이 오면 새로 만들지
 *       않고 그 행을 되살린다({@link #reviveDevicePaired}). 남은 이음은 일정을 읽는 쪽이 지운 일정과 함께 거르고, 같은 바깥 일정을 살아
 *       있는 일정에 짝지으면 그 일정으로 옮겨 간다({@link DevicePairSql#sync})
 * </ul>
 *
 * <p>부르는 쪽이 트랜잭션을 연다 — 표시와 이음 풀기가 함께 간다.
 */
final class ScheduleDeletionSql {

    /** 한 문장에 싣는 id 수. Postgres의 바인드 변수 상한(32,767)에 한참 못 미치게 끊는다. */
    private static final int CHUNK = 1000;

    /**
     * 되살릴 수 있게 지운 것. {@link ScheduleDeletedVia#restorable}과 같고, 그 뒤 모임이 완전히 지워진 행({@code deleted_team_id})은 뺀다 —
     * {@code team_id}가 비어 개인 일정으로 되살아난다.
     */
    static final String RESTORABLE = "(deleted_via IN ('APP', 'PROPOSAL') AND deleted_team_id IS NULL)";

    /**
     * 돌아갈 모임이 있다 — 개인 일정이거나, 그 모임이 진행 중(끝남·삭제 대기·운영자 숨김이 아님)이고 주인이 아직 멤버다. 아니면
     * 되살리지 않는다: 모임을 나간 사람의 모임 일정이나 끝난 모임의 일정이 생긴다. {@code schedules}를 별칭 없이 읽는 문장에 붙인다.
     */
    static final String TEAM_AVAILABLE =
            """
            (schedules.team_id IS NULL
             OR EXISTS (SELECT 1 FROM teams t
                          JOIN team_members tm ON tm.team_id = t.id AND tm.user_id = schedules.user_id
                         WHERE t.id = schedules.team_id AND t.status = 'ACTIVE' AND t.moderated_hidden_at IS NULL))
            """;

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
            if (!marked.isEmpty() && deletion.via() != ScheduleDeletedVia.SYNC) {
                jdbc.update(
                        "DELETE FROM calendar_event_links WHERE schedule_id IN (:ids)",
                        new MapSqlParameterSource("ids", marked));
            }
            deleted += marked.size();
        }
        return deleted;
    }

    /**
     * 동기화가 지운 그 사람의 일정 중 이 기기 캘린더의 바깥 일정과 아직 이어진 것을 되살린다 — 동기화를 다시 켜 같은 이벤트를 가져올 때
     * 새 일정을 만들지 않고 같은 id로 돌아오게. 사람이 지운 것은 되살리지 않는다(이음이 없다).
     *
     * @return 되살린 일정 id
     */
    List<UUID> reviveDevicePaired(UUID ownerId, String provider, Collection<String> eventIds) {
        if (eventIds.isEmpty()) {
            return List.of();
        }
        return jdbc.queryForList(
                """
                UPDATE schedules
                   SET deleted_at = NULL, deleted_by = NULL, deleted_via = NULL,
                       version = version + 1, updated_at = NOW()
                 WHERE user_id = :ownerId AND deleted_at IS NOT NULL AND deleted_via = 'SYNC' AND deleted_team_id IS NULL
                   AND id IN (SELECT l.schedule_id FROM calendar_event_links l
                                JOIN calendar_connections c ON c.id = l.connection_id
                               WHERE c.user_id = :ownerId AND c.provider_key = :provider AND c.reader = 'DEVICE'
                                 AND l.state = 'LINKED' AND l.external_event_id IN (:eventIds))
                RETURNING id
                """,
                new MapSqlParameterSource("ownerId", ownerId)
                        .addValue("provider", provider)
                        .addValue("eventIds", eventIds),
                UUID.class);
    }

    /**
     * 동기화가 지운, 서버가 가져온 일정(네이버 예약 등) 중 그 원본 이벤트의 것을 되살린다 — 가장 늦게 지운 하나. 연결을 끊었다 다시
     * 이으면 같은 예약이 같은 id로 돌아온다. 출처 칸(source_*)이 원본을 가리킨다.
     */
    Optional<UUID> reviveImported(UUID ownerId, String platform, String externalId) {
        return jdbc
                .queryForList(
                        """
                        UPDATE schedules
                           SET deleted_at = NULL, deleted_by = NULL, deleted_via = NULL,
                               version = version + 1, updated_at = NOW()
                         WHERE id = (SELECT id FROM schedules
                                      WHERE user_id = :ownerId AND source = 'IMPORTED' AND source_platform = :platform
                                        AND source_external_message_id = :externalId
                                        AND deleted_at IS NOT NULL AND deleted_via = 'SYNC' AND deleted_team_id IS NULL
                                      ORDER BY deleted_at DESC, id DESC LIMIT 1)
                        RETURNING id
                        """,
                        new MapSqlParameterSource("ownerId", ownerId)
                                .addValue("platform", platform)
                                .addValue("externalId", externalId),
                        UUID.class)
                .stream()
                .findFirst();
    }

    /**
     * 모임을 완전히 지우기 직전 — 그 모임의 살아 있는 일정을 지움 표시({@code TEAM_DELETED}, 서버가 지움)로 바꾸고 이음을 푼 뒤, 이미
     * 지운 일정까지 모두 {@code deleted_team_id}에 모임을 옮겨 적는다. 이어서 모임 행을 지우면 {@code team_id}가 비워진다(ON DELETE
     * SET NULL) — 일정 행과 딸린 것은 남고, 분석은 {@code deleted_team_id}로 모임을 잇는다.
     *
     * @return 새로 지운 수
     */
    int purgeTeam(UUID teamId) {
        MapSqlParameterSource params = new MapSqlParameterSource("teamId", teamId);
        List<UUID> marked = jdbc.queryForList(
                """
                UPDATE schedules
                   SET deleted_at = NOW(), deleted_via = 'TEAM_DELETED', version = version + 1, updated_at = NOW()
                 WHERE team_id = :teamId AND deleted_at IS NULL
                RETURNING id
                """,
                params,
                UUID.class);
        if (!marked.isEmpty()) {
            jdbc.update(
                    "DELETE FROM calendar_event_links WHERE schedule_id IN (:ids)",
                    new MapSqlParameterSource("ids", marked));
        }
        jdbc.update(
                "UPDATE schedules SET deleted_team_id = team_id WHERE team_id = :teamId AND deleted_at IS NOT NULL",
                params);
        return marked.size();
    }

    /**
     * 지움 표시를 지운다. 되살릴 수 있게 지운 그 사람의 일정만이다.
     *
     * @return 되살렸거나 이미 살아 있는 그 사람의 일정이다
     */
    RestoreOutcome restore(UUID ownerId, UUID scheduleId) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", scheduleId).addValue("ownerId", ownerId);
        int restored = jdbc.update(
                """
                UPDATE schedules
                   SET deleted_at = NULL, deleted_by = NULL, deleted_via = NULL,
                       version = version + 1, updated_at = NOW()
                 WHERE id = :id AND user_id = :ownerId AND deleted_at IS NOT NULL AND
                """
                        + RESTORABLE
                        + " AND "
                        + TEAM_AVAILABLE,
                params);
        if (restored > 0) {
            return RestoreOutcome.RESTORED;
        }
        String state = jdbc
                .queryForList(
                        "SELECT CASE WHEN deleted_at IS NULL THEN 'LIVE' WHEN "
                                + RESTORABLE
                                + " THEN 'TEAM' ELSE 'GONE' END FROM schedules"
                                + " WHERE id = :id AND user_id = :ownerId",
                        params,
                        String.class)
                .stream()
                .findFirst()
                .orElse("GONE");
        return switch (state) {
            case "LIVE" -> RestoreOutcome.RESTORED;
            case "TEAM" -> RestoreOutcome.TEAM_UNAVAILABLE;
            default -> RestoreOutcome.NOT_FOUND;
        };
    }
}
