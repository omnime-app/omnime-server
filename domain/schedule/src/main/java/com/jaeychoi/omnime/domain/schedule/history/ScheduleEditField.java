package com.jaeychoi.omnime.domain.schedule.history;

/**
 * 수정 기록 한 줄이 무엇을 바꿨는지(기획 2026-10-09). 새 칸(예: 모임 일정의 "참여자도 고칠 수 있음")은 여기에 값 하나와 {@link
 * ScheduleEditValue}에 칸 하나를 더해 넣는다 — 앱은 모르는 값을 건너뛴다.
 *
 * <p><b>적지 않는 것</b>: 완료 체크·하위 작업 체크·각자의 알림·각자의 종류·색. 체크는 함께 하는 일의 진행이지 일정의 내용이 아니고, 알림과 종류는
 * 사람마다 따로다.
 */
public enum ScheduleEditField {
    /** 제목. 값은 {@code title}. */
    TITLE,
    /** 날짜·시각·종일. 값은 {@code startAt}·{@code endAt}·{@code allDay}·{@code timezone}. */
    TIME,
    /** 장소. 값은 {@code location}, 없으면 값 자체가 비어 있다. */
    LOCATION,
    /** 메모. <b>바뀌었다는 것만</b> 적는다 — 앞뒤 값은 늘 비어 있다. 메모 글은 기록에 남기지 않는다. */
    NOTES,
    /** 반복 규칙. 값은 {@code recurrence}·{@code recurrenceWeekdays}·{@code recurrenceEndAt}. */
    RECURRENCE,
    /** 성격(종류의 성격 — 일정·할 일·챌린지·기념일·여정). 값은 {@code categoryType}, 없으면 값 자체가 비어 있다. */
    CATEGORY_TYPE,
    /** 여정의 코스. 바뀌었다는 것만 적는다 — 앞뒤 값은 늘 비어 있다. */
    COURSE,
    /** 하위 작업 목록(더함·뺌·이름 바꿈). 값은 {@code stepTitles} — 앞뒤 목록을 견주면 무엇이 달라졌는지 보인다. */
    STEPS,
    /**
     * 반복 일정의 한 회차만 바꾼 것(옮김·이름·장소·지움·원래대로). 값은 {@code occurrenceDate}(원래 날짜)와 그 회차의 예외 —
     * {@code cancelled}·{@code startAt}·{@code endAt}·{@code allDay}·{@code title}·{@code location}. 예외 칸이 모두 비어 있으면 계열
     * 그대로였다는 뜻이다.
     */
    OCCURRENCE,
    /**
     * 모임 일정의 "참여자도 수정할 수 있어요"(만든 사람만 바꾼다). 값은 {@code participantsCanEdit}. 모임 일정의 설정이지 일정 내용이 아니지만
     * 참여자의 자리(편집·체크만)를 바꾸므로 기록한다.
     */
    PARTICIPANTS_CAN_EDIT
}
