package com.jaeychoi.omnime.domain.schedule.model;

import java.util.UUID;

/**
 * 일정 검색 조건. 세 조건은 AND로 묶이고, 비어 있는 조건은 그 축으로 거르지 않는다는 뜻이다.
 *
 * <p>{@code text}는 제목·장소·설명 중 하나에라도 부분 일치하면 걸린다. 대소문자를 가리지 않으며
 * <b>리터럴로 다룬다</b> — 사용자가 입력한 {@code %}나 {@code _}는 와일드카드가 아니라 그 문자
 * 자체다. 공백뿐인 문자열은 조건 없음과 같다.
 *
 * <p>세 조건이 모두 비어 있는 검색도 유효하다. 그 경우 사용자의 일정 전체를 페이지로 돌려준다.
 *
 * <p>{@code sharedOnly}는 앱의 "공유" 종류다 — 공유받은 일정만 찾는다. 공유받은 일정에는 내 종류가 없으므로
 * {@code categoryId}와 함께 주면 아무것도 걸리지 않는다.
 */
public record ScheduleSearchCriteria(String text, UUID categoryId, SchedulePeriod period, boolean sharedOnly) {

    public ScheduleSearchCriteria {
        text = text == null || text.isBlank() ? null : text.trim();
        period = period == null ? SchedulePeriod.ALL : period;
    }

    public ScheduleSearchCriteria(String text, UUID categoryId, SchedulePeriod period) {
        this(text, categoryId, period, false);
    }
}
