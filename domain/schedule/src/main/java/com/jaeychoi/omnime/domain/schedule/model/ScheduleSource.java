package com.jaeychoi.omnime.domain.schedule.model;

/**
 * 일정의 출처. AI 해석에서 만들어진 일정과 사용자가 직접 만든 일정을 구분한다.
 *
 * <p>{@link #IMPORTED}는 외부 캘린더가 원본을 가진 일정이다. 서버가 그 캘린더에서 한 방향으로 가져와
 * 원본이 바뀌면 따라 바뀌고 원본이 사라지면 함께 사라진다. 그래서 <b>사용자가 고칠 수 없다</b> — 고친
 * 값은 다음 동기화가 원본으로 덮고, 지운 일정은 다음 동기화가 되살린다. 첫 사례는 네이버 예약이다.
 */
public enum ScheduleSource {
    MANUAL,
    AI,
    IMPORTED
}
