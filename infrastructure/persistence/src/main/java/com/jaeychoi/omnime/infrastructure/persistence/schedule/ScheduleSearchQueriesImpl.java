package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;

/**
 * 검색이 고르는 조건 중 <b>SQL이 맡는 몫</b>을 조립한다. 목록과 개수가 같은 조각을 이어 붙인다 — 따로 적으면 어긋난 순간
 * 개수와 목록이 다른 말을 한다.
 *
 * <p><b>있는 조건만 쿼리에 넣는다.</b> 예전에는 한 쿼리가 {@code :categoryId IS NULL OR ...},
 * {@code :period = 'ALL' OR ...}, {@code :cursorId IS NULL OR ...}로 모든 경우를 품었다. JDBC가 같은 문장을 다섯 번
 * 넘게 부르면 Postgres는 값을 보지 않고 짠 범용 계획을 쓰는데, 그 계획은 어느 갈래가 살아 있는지 몰라 덩어리마다 그 사람의
 * 일정을 전부 읽어 정렬했다 — 검색 한 번이 덩어리를 스물다섯 번까지 부른다. 조건이 늘 같은 모양이면 범용 계획도
 * {@code (user_id, start_at)} 인덱스를 정렬 순서대로 타고 {@code limit}에서 멈춘다.
 *
 * <p><b>커서는 행 비교다</b>({@code (s.startAt, s.id) > (:cursorStartAt, :cursorId)}). OR로 풀어 쓰면 인덱스의 시작
 * 지점이 되지 못해 앞쪽을 다시 훑는다.
 *
 * <p><b>글자 일치가 여기 없다.</b> 제목·장소·설명이 잠긴 칸이라 같은 글도 잠글 때마다 암호문이 달라 SQL로 비교할 수 없다.
 * 그 몫은 {@code JpaScheduleRepository}가 푼 다음 한다.
 *
 * <p>기간 조건에 반복 계열 분기가 있다. 계열 행의 {@code startAt}은 첫 회차의 시각일 뿐이라 그것만으로 판정하면 아직 매주
 * 돌고 있는 계열이 {@code PAST}로 빠진다. {@code UPCOMING}과 {@code PAST}는 서로의 여집합이라 {@code ALL}이 정확히 그
 * 합집합이 된다.
 */
class ScheduleSearchQueriesImpl implements ScheduleSearchQueries {

    /** 숨은 모임(삭제 대기 · 지움 · 운영자 숨김)의 일정은 모두의 목록에서 빠진다({@link ScheduleJpaRepository#TEAM_SCHEDULE_SHOWN}). */
    private static final String NOT_HIDDEN = " AND " + ScheduleJpaRepository.TEAM_SCHEDULE_SHOWN;

    private static final String OWNER = " WHERE s.userId = :userId" + NOT_HIDDEN;
    /** 함께하는 일정. 카테고리는 사람마다 달라 여기서 걸지 않는다 — 부르는 쪽이 멤버 행으로 id를 미리 고른다. */
    private static final String JOINED = " WHERE s.id IN :ids" + NOT_HIDDEN;

    private static final String CATEGORY = " AND s.categoryId = :categoryId";
    private static final String UPCOMING =
            """
             AND (COALESCE(s.endAt, s.startAt) >= :anchor
                  OR (s.recurrenceRule IS NOT NULL
                      AND s.recurrenceRule <> 'NONE'
                      AND (s.recurrenceEndAt IS NULL OR s.recurrenceEndAt >= :anchor)))
            """;
    private static final String PAST =
            """
             AND COALESCE(s.endAt, s.startAt) < :anchor
             AND (s.recurrenceRule IS NULL
                  OR s.recurrenceRule = 'NONE'
                  OR (s.recurrenceEndAt IS NOT NULL AND s.recurrenceEndAt < :anchor))
            """;
    private static final String AFTER_CURSOR = " AND (s.startAt, s.id) > (:cursorStartAt, :cursorId)";
    private static final String BEFORE_CURSOR = " AND (s.startAt, s.id) < (:cursorStartAt, :cursorId)";
    private static final String ASCENDING = " ORDER BY s.startAt ASC, s.id ASC";
    private static final String DESCENDING = " ORDER BY s.startAt DESC, s.id DESC";

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public List<ScheduleEntity> searchChunk(
            UUID userId,
            UUID categoryId,
            SchedulePeriod period,
            OffsetDateTime anchor,
            OffsetDateTime cursorStartAt,
            UUID cursorId,
            int limit) {
        TypedQuery<ScheduleEntity> query =
                chunkQuery(OWNER + (categoryId == null ? "" : CATEGORY), period, cursorId != null);
        query.setParameter("userId", userId);
        if (categoryId != null) {
            query.setParameter("categoryId", categoryId);
        }
        return chunk(query, period, anchor, cursorStartAt, cursorId, limit);
    }

    @Override
    public List<ScheduleEntity> searchJoinedChunk(
            Collection<UUID> ids,
            SchedulePeriod period,
            OffsetDateTime anchor,
            OffsetDateTime cursorStartAt,
            UUID cursorId,
            int limit) {
        TypedQuery<ScheduleEntity> query = chunkQuery(JOINED, period, cursorId != null);
        query.setParameter("ids", ids);
        return chunk(query, period, anchor, cursorStartAt, cursorId, limit);
    }

    @Override
    public long countSearch(UUID userId, UUID categoryId, SchedulePeriod period, OffsetDateTime anchor) {
        TypedQuery<Long> query = countQuery(OWNER + (categoryId == null ? "" : CATEGORY), period, anchor);
        query.setParameter("userId", userId);
        if (categoryId != null) {
            query.setParameter("categoryId", categoryId);
        }
        return query.getSingleResult();
    }

    @Override
    public long countJoinedSearch(Collection<UUID> ids, SchedulePeriod period, OffsetDateTime anchor) {
        TypedQuery<Long> query = countQuery(JOINED, period, anchor);
        query.setParameter("ids", ids);
        return query.getSingleResult();
    }

    // 과거를 포함하는 검색을 오름차순으로 주면 계정에서 가장 오래된 일정이 첫 화면을 차지한다. 정렬을 뒤집으면 커서
    // 비교도 함께 뒤집는다 — 어긋나면 덩어리 경계에서 항목이 중복되거나 누락된다.
    private TypedQuery<ScheduleEntity> chunkQuery(String scope, SchedulePeriod period, boolean continues) {
        boolean ascending = period == SchedulePeriod.UPCOMING;
        String jpql = "SELECT s FROM ScheduleEntity s" + scope + periodCondition(period)
                + (continues ? (ascending ? AFTER_CURSOR : BEFORE_CURSOR) : "")
                + (ascending ? ASCENDING : DESCENDING);
        return entityManager.createQuery(jpql, ScheduleEntity.class);
    }

    private static List<ScheduleEntity> chunk(
            TypedQuery<ScheduleEntity> query,
            SchedulePeriod period,
            OffsetDateTime anchor,
            OffsetDateTime cursorStartAt,
            UUID cursorId,
            int limit) {
        bindPeriod(query, period, anchor);
        if (cursorId != null) {
            query.setParameter("cursorStartAt", cursorStartAt).setParameter("cursorId", cursorId);
        }
        return query.setMaxResults(limit).getResultList();
    }

    private TypedQuery<Long> countQuery(String scope, SchedulePeriod period, OffsetDateTime anchor) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(s) FROM ScheduleEntity s" + scope + periodCondition(period), Long.class);
        bindPeriod(query, period, anchor);
        return query;
    }

    private static String periodCondition(SchedulePeriod period) {
        return switch (period) {
            case ALL -> "";
            case UPCOMING -> UPCOMING;
            case PAST -> PAST;
        };
    }

    private static void bindPeriod(TypedQuery<?> query, SchedulePeriod period, OffsetDateTime anchor) {
        if (period != SchedulePeriod.ALL) {
            query.setParameter("anchor", anchor);
        }
    }
}
