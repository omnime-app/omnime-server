package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;

/** 검색 후보를 읽는 쿼리. 조건 조립은 {@link ScheduleSearchQueriesImpl}에 있다. */
interface ScheduleSearchQueries {

    /**
     * 검색 후보 한 덩어리. {@code UPCOMING}은 가까운 것부터, 나머지는 최근 것부터 {@code limit}건. 커서가 없으면
     * 처음부터, 있으면 그 뒤를 잇는다.
     *
     * <p><b>글자로 거르지 않는다.</b> 부르는 쪽이 풀어서 거르므로 돌려주는 것은 훑을 후보이고, {@code limit}은 페이지
     * 크기가 아니라 한 번에 풀 덩어리다.
     */
    List<ScheduleEntity> searchChunk(
            UUID userId,
            UUID categoryId,
            SchedulePeriod period,
            OffsetDateTime anchor,
            OffsetDateTime cursorStartAt,
            UUID cursorId,
            int limit);

    /**
     * 종류·기간에 맞는 전체 수. 커서와 크기에 영향받지 않는다.
     *
     * <p><b>글자 검색에서는 이 값을 쓸 수 없다.</b> 글자 조건이 SQL에 없으므로 이것은 "검색에 걸리는 수"가 아니다.
     * 부르는 쪽이 글자 검색일 때는 세지 않는다.
     */
    long countSearch(UUID userId, UUID categoryId, SchedulePeriod period, OffsetDateTime anchor);

    /** {@link #searchChunk}를 함께하는 일정에. 카테고리는 부르는 쪽이 멤버 행으로 미리 고른다. */
    List<ScheduleEntity> searchJoinedChunk(
            Collection<UUID> ids,
            SchedulePeriod period,
            OffsetDateTime anchor,
            OffsetDateTime cursorStartAt,
            UUID cursorId,
            int limit);

    /** {@link #countSearch}를 함께하는 일정에. */
    long countJoinedSearch(Collection<UUID> ids, SchedulePeriod period, OffsetDateTime anchor);
}
