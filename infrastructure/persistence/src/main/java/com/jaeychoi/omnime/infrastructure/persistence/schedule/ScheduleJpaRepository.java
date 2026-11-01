package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface ScheduleJpaRepository
        extends JpaRepository<ScheduleEntity, UUID>,
                ScheduleSearchQueries,
                ScheduleBatchInserts,
                ScheduleDevicePairs,
                ScheduleImportLinks,
                ScheduleSoftDeletes,
                ScheduleShiftSides,
                ScheduleBaseSides {

    Optional<ScheduleEntity> findByIdAndUserId(UUID id, UUID userId);

    /**
     * 숨은 모임(삭제 대기 · 지움 · 운영자 숨김)의 일정이 아니다 — {@code VisibleTeams.scheduleShown}의 JPQL 판(별칭 {@code s}). 모임 곁 줄과
     * 모임의 PK로 짚는 반조인이라 {@code (user_id, start_at)} 계획을 흔들지 않는다(재설계 PR-D, 전에는 일정 칸 {@code team_hidden_at}).
     */
    String TEAM_SCHEDULE_SHOWN = " (NOT EXISTS (SELECT 1 FROM TeamScheduleLinkEntity hts, TeamStateEntity ht"
            + " WHERE hts.scheduleId = s.id AND ht.id = hts.teamId"
            + " AND (ht.status = 'PENDING_DELETE' OR ht.deletedAt IS NOT NULL OR ht.moderatedHiddenAt IS NOT NULL))) ";

    /**
     * id로 고른 그 사람의 일정. 달력 보기·AI 대상·공유 관리가 쓰는 목록 읽기라 삭제 대기 모임의 일정은 뺀다 — 모두에게 보이지
     * 않는 일정이다.
     */
    @Query("SELECT s FROM ScheduleEntity s WHERE s.id IN :ids AND s.userId = :userId AND " + TEAM_SCHEDULE_SHOWN)
    List<ScheduleEntity> findByIdInAndUserId(@Param("ids") Collection<UUID> ids, @Param("userId") UUID userId);

    /** id로 고른 함께하는 일정({@code JoinedScheduleQueries#findAllByIdIn}). 삭제 대기 모임의 일정은 뺀다. */
    @Query("SELECT s FROM ScheduleEntity s WHERE s.id IN :ids AND " + TEAM_SCHEDULE_SHOWN)
    List<ScheduleEntity> findVisibleByIdIn(@Param("ids") Collection<UUID> ids);

    @Query(
            """
            SELECT o.interpretationId, s.id FROM ScheduleEntity s, ScheduleOriginLinkEntity o
             WHERE o.scheduleId = s.id AND s.userId = :userId AND o.interpretationId IN :interpretationIds
            """)
    List<Object[]> findIdsByInterpretationIds(
            @Param("userId") UUID userId, @Param("interpretationIds") Collection<UUID> interpretationIds);

    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.userId = :userId
              AND """
                    + TEAM_SCHEDULE_SHOWN
                    + """
              AND (s.startAt >= :anchor OR COALESCE(s.endAt, s.startAt) > :anchor)
            ORDER BY s.startAt ASC, s.id ASC
            """)
    List<ScheduleEntity> findFromAnchor(
            @Param("userId") UUID userId, @Param("anchor") OffsetDateTime anchor, Pageable pageable);

    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.userId = :userId
              AND """
                    + TEAM_SCHEDULE_SHOWN
                    + """
              AND (s.startAt >= :anchor OR COALESCE(s.endAt, s.startAt) > :anchor)
              AND (s.startAt > :cursorStartAt OR (s.startAt = :cursorStartAt AND s.id > :cursorId))
            ORDER BY s.startAt ASC, s.id ASC
            """)
    List<ScheduleEntity> findAfterCursor(
            @Param("userId") UUID userId,
            @Param("anchor") OffsetDateTime anchor,
            @Param("cursorStartAt") OffsetDateTime cursorStartAt,
            @Param("cursorId") UUID cursorId,
            Pageable pageable);

    /** {@link #findFromAnchor}를 함께하는 일정에. */
    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.id IN :ids
              AND """
                    + TEAM_SCHEDULE_SHOWN
                    + """
              AND (s.startAt >= :anchor OR COALESCE(s.endAt, s.startAt) > :anchor)
            ORDER BY s.startAt ASC, s.id ASC
            """)
    List<ScheduleEntity> findJoinedFromAnchor(
            @Param("ids") Collection<UUID> ids, @Param("anchor") OffsetDateTime anchor, Pageable pageable);

    /** {@link #findAfterCursor}를 함께하는 일정에. */
    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.id IN :ids
              AND """
                    + TEAM_SCHEDULE_SHOWN
                    + """
              AND (s.startAt >= :anchor OR COALESCE(s.endAt, s.startAt) > :anchor)
              AND (s.startAt > :cursorStartAt OR (s.startAt = :cursorStartAt AND s.id > :cursorId))
            ORDER BY s.startAt ASC, s.id ASC
            """)
    List<ScheduleEntity> findJoinedAfterCursor(
            @Param("ids") Collection<UUID> ids,
            @Param("anchor") OffsetDateTime anchor,
            @Param("cursorStartAt") OffsetDateTime cursorStartAt,
            @Param("cursorId") UUID cursorId,
            Pageable pageable);

    /**
     * 겹치는 단일 일정과, 기간 안에 회차가 남아 있는 반복 계열을 함께 반환한다. 반복 계열은 첫 회차가
     * 기간보다 앞서도 포함해야 해서 겹침 조건만으로는 걸러진다.
     *
     * <p>{@code startAt >= :from}을 따로 두는 이유는 {@link #MATCHES_TARGET_REFERENCE}와 같다.
     *
     * <p><b>처음 해를 적은 매년 기념일은 등록한 날보다 앞선 기간에도 보낸다.</b> 그 계열은 등록한 날이
     * 아니라 처음 해부터 돈다 — 생일을 내년으로 등록하고 태어난 해를 적으면 지난 생일도 달력에 있어야
     * 한다. {@code startAt < :to}로 자르면 앱이 그 해의 회차를 셀 기회조차 없다. 그 해에 실제로 회차가
     * 있는지는 앱이 처음 해를 보고 가른다.
     *
     * <p><b>옮긴 회차가 기간과 겹치는 계열도 데려온다.</b> 끝난 계열의 마지막 회차를 끝 뒤로 옮겼거나 첫 회차를 계열
     * 시작보다 앞으로 옮기면, 계열의 칸만으로는 그 기간에 걸리지 않는다. 회차 예외는 일정마다 짚는다({@code o.scheduleId = s.id},
     * 색인 {@code idx_occurrence_overrides_moved}) — 예외의 주인 칸은 지웠다(재설계 PR-E, 일정 주인의 복사였다).
     */
    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.userId = :userId
              AND """
                    + TEAM_SCHEDULE_SHOWN
                    + """
              AND ((s.startAt < :to
                    AND (s.startAt >= :from OR COALESCE(s.endAt, s.startAt) > :from))
                   OR (s.recurrenceRule IS NOT NULL
                       AND s.recurrenceRule <> 'NONE'
                       AND (s.startAt < :to OR EXISTS (SELECT 1 FROM ScheduleAnniversaryLinkEntity a
                                                       WHERE a.scheduleId = s.id AND a.sinceYear IS NOT NULL))
                       AND (s.recurrenceEndAt IS NULL OR s.recurrenceEndAt >= :from))
                   OR EXISTS (SELECT 1 FROM ScheduleOccurrenceOverrideEntity o
                              WHERE o.scheduleId = s.id
                                AND o.startAt IS NOT NULL
                                AND o.startAt < :to
                                AND (o.startAt >= :from OR COALESCE(o.endAt, o.startAt) > :from)))
            ORDER BY s.startAt ASC, s.id ASC
            """)
    List<ScheduleEntity> findOverlapping(
            @Param("userId") UUID userId, @Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);

    /**
     * {@link #findOverlapping}과 같은 조건을 <b>함께하는 일정</b>에. 거르는 자리만 소유자 대신 일정 id다. 회차 예외는 그 일정의 것이라
     * 일정 id로 잇는다. 조건을 바꾸면 둘을 함께 바꾼다 — 시험
     * {@code JpaJoinedScheduleQueriesTest}가 같은 일정을 두 길로 읽어 맞춰 본다.
     */
    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.id IN :ids
              AND """
                    + TEAM_SCHEDULE_SHOWN
                    + """
              AND ((s.startAt < :to
                    AND (s.startAt >= :from OR COALESCE(s.endAt, s.startAt) > :from))
                   OR (s.recurrenceRule IS NOT NULL
                       AND s.recurrenceRule <> 'NONE'
                       AND (s.startAt < :to OR EXISTS (SELECT 1 FROM ScheduleAnniversaryLinkEntity a
                                                       WHERE a.scheduleId = s.id AND a.sinceYear IS NOT NULL))
                       AND (s.recurrenceEndAt IS NULL OR s.recurrenceEndAt >= :from))
                   OR EXISTS (SELECT 1 FROM ScheduleOccurrenceOverrideEntity o
                              WHERE o.scheduleId = s.id
                                AND o.startAt IS NOT NULL
                                AND o.startAt < :to
                                AND (o.startAt >= :from OR COALESCE(o.endAt, o.startAt) > :from)))
            ORDER BY s.startAt ASC, s.id ASC
            """)
    List<ScheduleEntity> findJoinedOverlapping(
            @Param("ids") Collection<UUID> ids, @Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);

    /** 며칠째 기념일(반복 없음 + 회차 목록). 회차는 첫날에서 한참 뒤에 와서 겹침으로는 걸리지 않는다. */
    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.userId = :userId
              AND """
                    + TEAM_SCHEDULE_SHOWN
                    + """
              AND (s.recurrenceRule IS NULL OR s.recurrenceRule = 'NONE')
              AND EXISTS (SELECT 1 FROM ScheduleAnniversaryLinkEntity a
                          WHERE a.scheduleId = s.id AND a.milestoneDays IS NOT NULL)
              AND s.startAt < :to
            ORDER BY s.startAt ASC, s.id ASC
            """)
    List<ScheduleEntity> findCountingDaysStartedBefore(@Param("userId") UUID userId, @Param("to") OffsetDateTime to);

    /** {@link #findCountingDaysStartedBefore}를 함께하는 일정에. */
    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.id IN :ids
              AND """
                    + TEAM_SCHEDULE_SHOWN
                    + """
              AND (s.recurrenceRule IS NULL OR s.recurrenceRule = 'NONE')
              AND EXISTS (SELECT 1 FROM ScheduleAnniversaryLinkEntity a
                          WHERE a.scheduleId = s.id AND a.milestoneDays IS NOT NULL)
              AND s.startAt < :to
            ORDER BY s.startAt ASC, s.id ASC
            """)
    List<ScheduleEntity> findJoinedCountingDaysStartedBefore(
            @Param("ids") Collection<UUID> ids, @Param("to") OffsetDateTime to);

    /**
     * 대상 후보를 고르는 조건. <b>두 방향 쿼리가 이 문자열 하나를 함께 쓴다</b> —
     * 검색 조건을 {@link ScheduleSearchQueriesImpl} 한 곳에서 조립하는 것과 같은 이유다. 따로 적으면 어긋난 순간 한쪽만
     * 다른 후보를 본다.
     *
     * <p><b>파라미터가 비면 그 조건이 스스로 빠진다.</b> AI가 무엇을 채워 줄지 알 수 없어서, 조건을
     * 필수로 두면 말해 주지 않은 요청이 통째로 죽는다.
     *
     * <p><b>조건을 끄는 일은 전부 불리언 깃발로 한다.</b> {@code :param IS NULL}로 쓰면 Postgres가
     * 그 자리의 파라미터 타입을 알아내지 못해 <b>준비 단계에서 통째로 실패한다</b> —
     * {@code could not determine data type of parameter $2}. 값이 null인지와 무관하게 매번 나므로
     * 변경·취소의 대상 찾기가 전부 죽었다. 깃발이 참일 때도 값 자리에는 앵커를 넣어 타입을 알려 준다.
     *
     * <p>기간을 <b>겹침</b>으로 보는 것과 반복 계열을 따로 살리는 것은 {@link #findOverlapping}에서
     * 그대로 가져왔다. {@code startAt}만 보면 기간 일정이 빠지고, 반복 계열은 {@code startAt}이 첫
     * 회차라 오래된 계열일수록 범위에서 빠진다.
     *
     * <p><b>시작 시각이 {@code from}과 같은 길이 0짜리 일정을 위해 {@code startAt >= :from}을 따로
     * 둔다.</b> 끝을 말해 주지 않은 일정은 {@code endAt = startAt}으로 저장돼 길이가 0이고, 종일
     * 일정은 그 날 00:00에서 시작한다. 겹침을 {@code endAt > from}으로만 보면 "오늘 일정"의 {@code from}이
     * 정확히 00:00이라 그 날의 종일 일정이 전부 빠졌다.
     *
     * <p><b>카테고리 조건도 여기서 건다.</b> 하위 작업은 할 일 종류의 일정만 가리킬 수 있는데, 상한만큼 꺼낸 뒤에
     * 거르면 할 일 일정이 상한 밖으로 밀려 있을 때 하나도 남지 않는다. 목록 파라미터도 깃발로 끄고, 끈 자리에는
     * 아무도 갖지 않는 id 하나를 넣는다 — 빈 목록의 {@code IN ()}은 방언마다 다르게 풀린다.
     */
    // 근무표가 만든 근무(게시본 칸이 가리키는 일정)는 대상이 아니다 — 근무는 근무표에서만 바뀐다.
    String MATCHES_TARGET_REFERENCE =
            """
            s.userId = :userId
              AND NOT EXISTS (SELECT 1 FROM ScheduleOriginLinkEntity so
                              WHERE so.scheduleId = s.id AND so.kind = 'CALENDAR_SERVER')
              AND """
                    + TEAM_SCHEDULE_SHOWN
                    + """
              AND NOT EXISTS (SELECT 1 FROM RosterCellLinkEntity c WHERE c.scheduleId = s.id)
              AND (:fromUnset = TRUE
                   OR s.startAt >= :from
                   OR COALESCE(s.endAt, s.startAt) > :from
                   OR (s.recurrenceRule IS NOT NULL
                       AND s.recurrenceRule <> 'NONE'
                       AND (s.recurrenceEndAt IS NULL OR s.recurrenceEndAt >= :from))
                   OR EXISTS (SELECT 1 FROM ScheduleOccurrenceOverrideEntity o
                              WHERE o.scheduleId = s.id
                                AND o.startAt IS NOT NULL
                                AND (o.startAt >= :from OR COALESCE(o.endAt, o.startAt) > :from)))
              AND (:toUnset = TRUE
                   OR s.startAt < :to
                   OR EXISTS (SELECT 1 FROM ScheduleOccurrenceOverrideEntity o
                              WHERE o.scheduleId = s.id
                                AND o.startAt IS NOT NULL
                                AND o.startAt < :to))
              AND (:allDayUnset = TRUE OR s.allDay = :allDay)
              AND (:onlyCategoriesUnset = TRUE OR s.categoryId IN :onlyCategoryIds)
              AND (:exceptCategoriesUnset = TRUE
                   OR s.categoryId IS NULL
                   OR s.categoryId NOT IN :exceptCategoryIds)
            """;

    /**
     * <b>생성자 프로젝션을 쓰지 않는다.</b> 예전에는 {@code SELECT new ScheduleTargetRow(s.id, s.title,
     * …)}로 필요한 칸만 꺼냈는데, 제목과 설명이 잠긴 칸으로 옮겨 가면서 <b>SQL이 꺼낼 수 있는 값이
     * 아니게 됐다</b> — 푸는 열쇠는 DB 밖에 있다. 엔티티를 받아 부르는 쪽에서 푼다.
     */
    String TARGET_PROJECTION = "SELECT s FROM ScheduleEntity s WHERE ";

    /**
     * 앵커 이후 후보를 가까운 순으로. <b>{@code ORDER BY abs(startAt - anchor)}를 쓰지 않는 이유는
     * 인덱스를 못 타기 때문이다</b> — {@code (user_id, start_at)}를 앞뒤로 각각 읽어 합치면 그대로 쓴다.
     */
    @Query(TARGET_PROJECTION + MATCHES_TARGET_REFERENCE + " AND s.startAt >= :anchor ORDER BY s.startAt ASC, s.id ASC")
    List<ScheduleEntity> findTargetsAtOrAfter(
            @Param("userId") UUID userId,
            @Param("fromUnset") boolean fromUnset,
            @Param("from") OffsetDateTime from,
            @Param("toUnset") boolean toUnset,
            @Param("to") OffsetDateTime to,
            @Param("allDayUnset") boolean allDayUnset,
            @Param("allDay") boolean allDay,
            @Param("onlyCategoriesUnset") boolean onlyCategoriesUnset,
            @Param("onlyCategoryIds") Collection<UUID> onlyCategoryIds,
            @Param("exceptCategoriesUnset") boolean exceptCategoriesUnset,
            @Param("exceptCategoryIds") Collection<UUID> exceptCategoryIds,
            @Param("anchor") OffsetDateTime anchor,
            Pageable pageable);

    /**
     * 앵커 이전 후보를 가까운 순으로. <b>양쪽에서 상한만큼 전부 읽는다</b> — 한쪽이 비었을 때 반대쪽이
     * 채워야 하기 때문이다. 미래에 세 건뿐이면 과거에서 열일곱 건을 가져와야 한다.
     */
    @Query(TARGET_PROJECTION + MATCHES_TARGET_REFERENCE + " AND s.startAt < :anchor ORDER BY s.startAt DESC, s.id DESC")
    List<ScheduleEntity> findTargetsBefore(
            @Param("userId") UUID userId,
            @Param("fromUnset") boolean fromUnset,
            @Param("from") OffsetDateTime from,
            @Param("toUnset") boolean toUnset,
            @Param("to") OffsetDateTime to,
            @Param("allDayUnset") boolean allDayUnset,
            @Param("allDay") boolean allDay,
            @Param("onlyCategoriesUnset") boolean onlyCategoriesUnset,
            @Param("onlyCategoryIds") Collection<UUID> onlyCategoryIds,
            @Param("exceptCategoriesUnset") boolean exceptCategoriesUnset,
            @Param("exceptCategoryIds") Collection<UUID> exceptCategoryIds,
            @Param("anchor") OffsetDateTime anchor,
            Pageable pageable);

    /**
     * 마감이 지났는데 아직 체크하지 않은 일정.
     *
     * <p><b>반복하는 일정은 뺀다.</b> 반복의 지난 회차는 오늘로 넘어오지 않는다 — 그래서 회차가 하나뿐이고,
     * 완료 기록이 하나라도 있으면 끝낸 것이다. 회차를 날짜로 맞춰 보지 않는 이유도 이것이다.
     *
     * <p>마감은 {@code COALESCE(endAt, startAt)}이다. 끝을 적지 않은 일정은 시작이 곧 마감이다.
     */
    String IS_OVERDUE = "s.userId = :userId AND s.categoryId IN :categoryIds AND ";

    /**
     * 함께하는 일정의 밀린 일. 종류로 이 쿼리가 거르지 않는다 — 부르는 쪽이 소유자 종류의 성격으로 id를 미리 고른다. 체크는 함께 보는 값이라 완료 기록은 누구의 것이든 같다.
     */
    String IS_JOINED_OVERDUE = "s.id IN :ids AND ";

    /** 두 쪽이 함께 쓰는 나머지 조건. */
    String OVERDUE = TEAM_SCHEDULE_SHOWN
            + """
              AND (s.recurrenceRule IS NULL OR s.recurrenceRule = 'NONE')
              AND COALESCE(s.endAt, s.startAt) < :asOf
              AND COALESCE(s.endAt, s.startAt) >= :since
              AND NOT EXISTS (
                  SELECT 1 FROM ScheduleCheckLinkEntity c WHERE c.scheduleId = s.id)
            """;

    @Query("SELECT s FROM ScheduleEntity s WHERE " + IS_OVERDUE + OVERDUE
            + " ORDER BY COALESCE(s.endAt, s.startAt) DESC")
    List<ScheduleEntity> findOverdue(
            @Param("userId") UUID userId,
            @Param("categoryIds") Collection<UUID> categoryIds,
            @Param("since") OffsetDateTime since,
            @Param("asOf") OffsetDateTime asOf,
            Pageable pageable);

    @Query("SELECT COUNT(s) FROM ScheduleEntity s WHERE " + IS_OVERDUE + OVERDUE)
    long countOverdue(
            @Param("userId") UUID userId,
            @Param("categoryIds") Collection<UUID> categoryIds,
            @Param("since") OffsetDateTime since,
            @Param("asOf") OffsetDateTime asOf);

    @Query("SELECT s FROM ScheduleEntity s WHERE " + IS_JOINED_OVERDUE + OVERDUE
            + " ORDER BY COALESCE(s.endAt, s.startAt) DESC")
    List<ScheduleEntity> findJoinedOverdue(
            @Param("ids") Collection<UUID> ids,
            @Param("since") OffsetDateTime since,
            @Param("asOf") OffsetDateTime asOf,
            Pageable pageable);

    @Query("SELECT COUNT(s) FROM ScheduleEntity s WHERE " + IS_JOINED_OVERDUE + OVERDUE)
    long countJoinedOverdue(
            @Param("ids") Collection<UUID> ids,
            @Param("since") OffsetDateTime since,
            @Param("asOf") OffsetDateTime asOf);

    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.userId = :userId AND s.categoryId = :categoryId
            ORDER BY s.startAt
            """)
    List<ScheduleEntity> findAllByCategoryId(@Param("userId") UUID userId, @Param("categoryId") UUID categoryId);

    /**
     * 카테고리마다 살아 있는 일정이 몇 건인지. 카테고리를 지울지 정하는 화면이 쓴다.
     *
     * <p><b>지운 일정은 세지 않는다</b>(엔티티가 지움 표시를 거른다) — 휴지통에 있는 것 때문에 0건이 아니면
     * 지울 후보를 찾을 수 없다. 카테고리가 붙지 않은 일정은 묶을 키가 없어 빠진다.
     *
     * <p>목록 한 번에 한 번만 부른다. 카테고리마다 세면 질의가 스무 번 난다.
     */
    @Query(
            """
            SELECT s.categoryId, COUNT(s)
            FROM ScheduleEntity s
            WHERE s.userId = :userId AND s.categoryId IS NOT NULL
            GROUP BY s.categoryId
            """)
    List<Object[]> countActiveByCategoryId(@Param("userId") UUID userId);

    /**
     * 회차 예외를 쓴 요청이 부모 일정의 버전을 올린다 — <b>읽은 그 버전일 때만</b>. 0을 돌려주면 그 사이 다른 요청이 이
     * 일정을 먼저 고쳤다. {@code updated_at}도 바꿔 "그거·방금 고친 일정"과 앱 동기화가 바뀐 것을 알게 한다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE ScheduleEntity s SET s.version = s.version + 1, s.updatedAt = CURRENT_TIMESTAMP
            WHERE s.id = :id AND s.userId = :userId AND s.version = :version AND s.deletedAt IS NULL
            """)
    int bumpVersion(@Param("id") UUID id, @Param("userId") UUID userId, @Param("version") long version);

    /**
     * 사용자 프로필의 시간대. 회차 예외의 키 날짜를 세는 자다 — 계열을 저장하며 예외를 정리할 때 쓴다. 사용자 표는 이
     * 어댑터의 관심사가 아니라 칸 하나만 읽는다.
     */
    @Query(value = "SELECT timezone FROM users WHERE id = :userId", nativeQuery = true)
    Optional<String> findUserTimezone(@Param("userId") UUID userId);
}
