package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleMatchText;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleMatchVector;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleMatchVectors;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;
import com.jaeychoi.omnime.support.common.crypto.DataDecryptionException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 일정의 의미 벡터를 잠가서 두고 꺼낸다.
 *
 * <p><b>JPA 엔티티로 매지 않는다.</b> 벡터 표는 일정 애그리거트 밖이다 — 다시 뜨는 일이 일정의 {@code version}을
 * 올리면 그 사이 사용자가 고친 요청이 이유 없이 낙관적 잠금에 진다. 그래서 SQL로 직접 다룬다.
 *
 * <p>벡터는 float32 리틀엔디언 바이트를 Base64 글로 옮겨 제목과 같은 열쇠({@link DataCipher})로 잠근다. 384차원이면
 * 잠근 뒤 2KB 남짓이다.
 */
@Slf4j
@RequiredArgsConstructor
class JdbcScheduleMatchVectors implements ScheduleMatchVectors {

    /**
     * 대상이 될 수 있는 일정. 대상 찾기의 조회({@code ScheduleJpaRepository.MATCHES_TARGET_REFERENCE})와 같다. 삭제 대기 모임의
     * 일정은 AI에게도 보이지 않는다.
     */
    // CALENDAR-TABLES-LEGACY: 읽기 전용을 source = 'IMPORTED'로 가른다 — A2에서 schedules.read_only로
    // 바꾼다(calendar-tables-redesign-2026-10-26)
    private static final String TARGETABLE =
            "s.team_hidden_at IS NULL AND s.status = 'ACTIVE' AND s.source <> 'IMPORTED' ";

    private final NamedParameterJdbcTemplate jdbc;
    private final DataCipher cipher;

    /**
     * 반복 계열은 거리를 0으로 친다 — 그 {@code start_at}은 첫 회차라 거리로 재면 살아 있는 계열이 밀려난다. 나머지는
     * 앵커와의 거리순이다. 거리 정렬은 색인을 못 타지만 한 사람의 일정 안에서만 돈다.
     */
    @Override
    public List<ScheduleMatchVector> findForTargets(UUID userId, ScheduleTargetQuery query, String model) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("model", model)
                .addValue("anchor", query.anchor())
                .addValue("limit", query.limit());
        StringBuilder sql = new StringBuilder(
                """
                SELECT s.id, s.version, e.embedding_enc
                  FROM schedules s
                  LEFT JOIN schedule_match_embeddings e ON e.schedule_id = s.id AND e.model = :model
                 WHERE s.user_id = :userId AND\s""");
        sql.append(TARGETABLE);
        if (query.allDay() != null) {
            sql.append(" AND s.all_day = :allDay");
            params.addValue("allDay", query.allDay());
        }
        if (!query.onlyCategoryIds().isEmpty()) {
            sql.append(" AND s.category_id IN (:only)");
            params.addValue("only", query.onlyCategoryIds());
        }
        if (!query.exceptCategoryIds().isEmpty()) {
            sql.append(" AND (s.category_id IS NULL OR s.category_id NOT IN (:except))");
            params.addValue("except", query.exceptCategoryIds());
        }
        sql.append(
                """
                 ORDER BY CASE WHEN s.recurrence_rule IS NOT NULL AND s.recurrence_rule <> 'NONE' THEN 0
                               ELSE abs(extract(epoch FROM (s.start_at - :anchor))) END,
                          s.id
                 LIMIT :limit""");
        return jdbc.query(sql.toString(), params, (rs, row) -> vectorRow(rs));
    }

    @Override
    public List<ScheduleMatchVector> findForSchedules(Collection<UUID> scheduleIds, String model) {
        if (scheduleIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                """
                SELECT s.id, s.version, e.embedding_enc
                  FROM schedules s
                  LEFT JOIN schedule_match_embeddings e ON e.schedule_id = s.id AND e.model = :model
                 WHERE s.id IN (:ids) AND\s"""
                        + TARGETABLE
                        + " ORDER BY s.id",
                new MapSqlParameterSource().addValue("ids", scheduleIds).addValue("model", model),
                (rs, row) -> vectorRow(rs));
    }

    /** 채우기({@link #findMissing})와 같은 거름을 건다 — 가져온 일정·지운 일정은 대상이 아니라 뜨지 않는다. */
    @Override
    public List<ScheduleMatchText> textsOf(UUID userId, Collection<UUID> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return List.of();
        }
        return texts(
                "SELECT s.id, s.version, s.title_enc, s.description_enc FROM schedules s"
                        + " WHERE s.user_id = :userId AND s.id IN (:ids) AND "
                        + TARGETABLE,
                new MapSqlParameterSource().addValue("userId", userId).addValue("ids", scheduleIds));
    }

    @Override
    public List<ScheduleMatchText> findMissing(String model, UUID after, int limit) {
        MapSqlParameterSource params =
                new MapSqlParameterSource().addValue("model", model).addValue("limit", limit);
        String afterClause = "";
        if (after != null) {
            afterClause = " AND s.id > :after";
            params.addValue("after", after);
        }
        return texts(
                """
                SELECT s.id, s.version, s.title_enc, s.description_enc
                  FROM schedules s
                  LEFT JOIN schedule_match_embeddings e ON e.schedule_id = s.id AND e.model = :model
                 WHERE e.schedule_id IS NULL AND\s"""
                        + TARGETABLE
                        + afterClause
                        + " ORDER BY s.id LIMIT :limit",
                params);
    }

    /**
     * 일정이 읽은 버전 그대로일 때만 넣는다. 한 문장이라 "확인하고 넣기" 사이에 틈이 없다. 그래도 제목을 고치는
     * 트랜잭션과 엇갈려 옛 벡터가 남을 수 있는데, 그쪽이 커밋 뒤에 새 글로 다시 뜨게 알리므로 곧 덮인다.
     */
    @Override
    public boolean store(UUID scheduleId, long version, String model, float[] vector) {
        return jdbc.update(
                        """
                        INSERT INTO schedule_match_embeddings (schedule_id, embedding_enc, model)
                        SELECT s.id, :enc, :model FROM schedules s WHERE s.id = :id AND s.version = :version
                        ON CONFLICT (schedule_id) DO UPDATE
                           SET embedding_enc = EXCLUDED.embedding_enc, model = EXCLUDED.model, created_at = now()
                        """,
                        new MapSqlParameterSource()
                                .addValue("id", scheduleId)
                                .addValue("version", version)
                                .addValue("model", model)
                                .addValue("enc", cipher.seal(encode(vector))))
                == 1;
    }

    private List<ScheduleMatchText> texts(String sql, MapSqlParameterSource params) {
        List<ScheduleMatchText> texts = new ArrayList<>();
        jdbc.query(sql, params, rs -> {
            UUID id = rs.getObject("id", UUID.class);
            try {
                texts.add(new ScheduleMatchText(
                        id,
                        rs.getLong("version"),
                        open(rs.getBytes("title_enc")),
                        open(rs.getBytes("description_enc"))));
            } catch (DataDecryptionException unreadable) {
                // 한 행 때문에 나머지를 버리지 않는다. 못 푸는 행은 벡터도 못 뜬다.
                log.warn("schedule {} text unreadable, skipped for matching: {}", id, unreadable.toString());
            }
        });
        return texts;
    }

    private ScheduleMatchVector vectorRow(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        long version = rs.getLong("version");
        byte[] sealed = rs.getBytes("embedding_enc");
        if (sealed == null) {
            return new ScheduleMatchVector(id, version, null);
        }
        try {
            return new ScheduleMatchVector(id, version, decode(cipher.open(sealed)));
        } catch (RuntimeException unreadable) {
            // 못 푸는 벡터는 없는 것으로 본다. 다시 뜨면 덮인다.
            log.warn("schedule {} match vector unreadable: {}", id, unreadable.toString());
            return new ScheduleMatchVector(id, version, null);
        }
    }

    private String open(byte[] sealed) {
        return sealed == null ? null : cipher.open(sealed);
    }

    static String encode(float[] vector) {
        ByteBuffer buffer = ByteBuffer.allocate(vector.length * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (float value : vector) {
            buffer.putFloat(value);
        }
        return Base64.getEncoder().encodeToString(buffer.array());
    }

    static float[] decode(String encoded) {
        ByteBuffer buffer = ByteBuffer.wrap(Base64.getDecoder().decode(encoded)).order(ByteOrder.LITTLE_ENDIAN);
        float[] vector = new float[buffer.remaining() / Float.BYTES];
        for (int i = 0; i < vector.length; i++) {
            vector[i] = buffer.getFloat();
        }
        return vector;
    }
}
