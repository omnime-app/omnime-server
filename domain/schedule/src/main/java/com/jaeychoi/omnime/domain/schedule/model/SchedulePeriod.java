package com.jaeychoi.omnime.domain.schedule.model;

/**
 * 검색이 훑을 시간 범위. {@link #UPCOMING}과 {@link #PAST}는 서로의 여집합이라 어떤 일정도 두 값
 * 모두에 걸리거나 어느 쪽에도 빠지지 않는다.
 *
 * <p>기준은 시작 시각이 아니라 "이미 끝났는가"다({@code COALESCE(endAt, startAt)}). 진행 중인 일정은
 * 시작이 과거여도 {@link #UPCOMING}이다.
 *
 * <p>반복 계열은 저장된 행 하나가 계열 전체를 뜻하므로 첫 회차의 시각이 아니라 계열이 끝났는지로
 * 판정한다. {@code recurrenceEndAt}이 비어 있으면 끝나지 않는 계열이라 언제 조회해도
 * {@link #UPCOMING}이다.
 */
public enum SchedulePeriod {
    ALL,
    UPCOMING,
    PAST
}
