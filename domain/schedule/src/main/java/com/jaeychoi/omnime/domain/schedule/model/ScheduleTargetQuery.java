package com.jaeychoi.omnime.domain.schedule.model;

import java.time.OffsetDateTime;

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
 */
public record ScheduleTargetQuery(
        OffsetDateTime from, OffsetDateTime to, String location, Boolean allDay, OffsetDateTime anchor, int limit) {

    public ScheduleTargetQuery {
        if (anchor == null) {
            throw new IllegalArgumentException("anchor is required: it decides which candidates survive the limit");
        }
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive");
        }
        location = location == null || location.isBlank() ? null : location.strip();
    }
}
