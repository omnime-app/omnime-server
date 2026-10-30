package com.jaeychoi.omnime.domain.schedule.model;

/**
 * 일정의 출처. 사용자가 직접 만든 일정, AI 해석에서 만들어진 일정, 바깥 캘린더에서 가져온 일정을 가른다.
 *
 * <p>{@link #CALENDAR}는 바깥 캘린더가 원본인 일정이다 — 아이폰 캘린더 동기화가 가져온 것과 서버가 네이버 예약에서 가져온 것
 * 모두. <b>고칠 수 있는지는 출처가 아니라 {@link Schedule#readOnly()}가 말한다.</b> 네이버 예약처럼 한 방향으로만 가져오는
 * 연결의 일정은 읽기 전용이고(고친 값은 다음 동기화가 원본으로 덮는다), 아이폰처럼 양쪽으로 맞추는 연결의 일정은 고칠 수 있다.
 * 짝(이음)을 풀어도 출처는 그대로다 — 어디서 왔는지는 사라지지 않는다(calendar-tables-redesign-2026-10-26, 배포 B).
 */
public enum ScheduleSource {
    MANUAL,
    AI,
    CALENDAR
}
