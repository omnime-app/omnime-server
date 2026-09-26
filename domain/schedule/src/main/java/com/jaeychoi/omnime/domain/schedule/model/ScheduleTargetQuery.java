package com.jaeychoi.omnime.domain.schedule.model;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;

/**
 * AI가 가리킨 기존 일정을 찾는 조건. <b>필수는 아무것도 없다.</b>
 *
 * <p>입력이 말해 주지 않은 것은 모델도 채우지 못한다 — "발표 준비 자료 일주일 미뤄줘"에는 그 일정이
 * 언제인지가 없고, "회의 취소"에는 장소가 없다. 조건을 필수로 두면 그런 요청이 통째로 죽으므로 조회는
 * <b>있는 것만 붙인다.</b>
 *
 * <p>{@code anchor}는 <b>그 명령이 가리킨 날</b>이다. 조건이 느슨하면 후보가 수백 건이 될 수 있는데,
 * 그중 무엇을 남길지를 이 값과의 거리가 정한다. 범위를 말했으면 그 범위가, 말하지 않았으면 명령을 내린
 * 시각이 그 날이다.
 *
 * <p>{@code limit}이 필요한 이유는 다음 단계가 임베딩이기 때문이다. 비용이 후보 수에 비례하므로
 * <b>여기서 끊는 것이 그 비용의 상한</b>이 된다.
 *
 * <p><b>거르는 조건은 전부 상한보다 먼저 걸린다.</b> 상한만큼 꺼낸 뒤에 거르면 맞는 일정이 상한 밖으로 밀려
 * 있을 때 하나도 남지 않는다 — 일정이 많은 주에 장소나 종류로 가리킨 일정을 못 찾던 까닭이다.
 *
 * @param onlyCategoryIds 이 카테고리의 일정만. 비었으면 거르지 않는다. 하위 작업을 넣을 할 일 일정을 찾을 때 쓴다
 * @param exceptCategoryIds 이 카테고리의 일정은 빼고. 카테고리가 없는 일정은 남는다. 할 일이 <b>아닌</b> 일정을
 *     찾을 때 쓴다
 */
public record ScheduleTargetQuery(
        OffsetDateTime from,
        OffsetDateTime to,
        String location,
        Boolean allDay,
        OffsetDateTime anchor,
        int limit,
        Set<UUID> onlyCategoryIds,
        Set<UUID> exceptCategoryIds,
        /**
         * 회차를 셀 시간대 — 사용자의 것. 기간을 말했으면 반복 계열은 그 안에 실제 회차가 있을 때만 남는데, 어느 날인지는
         * 보는 사람의 시간대가 정한다. 비었으면 일정 자신의 시간대로 센다.
         */
        ZoneId zone) {

    /** 회차를 셀 시간대를 따로 정하지 않은 조회. */
    public ScheduleTargetQuery(
            OffsetDateTime from,
            OffsetDateTime to,
            String location,
            Boolean allDay,
            OffsetDateTime anchor,
            int limit,
            Set<UUID> onlyCategoryIds,
            Set<UUID> exceptCategoryIds) {
        this(from, to, location, allDay, anchor, limit, onlyCategoryIds, exceptCategoryIds, null);
    }

    /** 종류로 거르지 않는 조회. */
    public ScheduleTargetQuery(
            OffsetDateTime from, OffsetDateTime to, String location, Boolean allDay, OffsetDateTime anchor, int limit) {
        this(from, to, location, allDay, anchor, limit, Set.of(), Set.of(), null);
    }

    public ScheduleTargetQuery {
        if (anchor == null) {
            throw new IllegalArgumentException("anchor is required: it decides which candidates survive the limit");
        }
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive");
        }
        location = location == null || location.isBlank() ? null : location.strip();
        onlyCategoryIds = onlyCategoryIds == null ? Set.of() : Set.copyOf(onlyCategoryIds);
        exceptCategoryIds = exceptCategoryIds == null ? Set.of() : Set.copyOf(exceptCategoryIds);
    }
}
