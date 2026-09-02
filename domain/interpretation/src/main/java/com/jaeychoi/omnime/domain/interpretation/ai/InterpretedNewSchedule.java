package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;

/**
 * 생성이 만들려는 <b>새 일정</b>. 변경·취소에는 없다.
 *
 * <p>생성만 따로 담는 이유는 같은 이름이 조치마다 다른 것을 뜻하기 때문이다 — 여기 {@code title}은
 * 새로 만들 일정의 이름이지만, 변경·취소의 이름은 <b>기존 일정을 가리키는 말</b>이라
 * {@link ScheduleReference#query()}에 있다. 한 칸에 두면 "주간 팀 회의"가 모델이 줄여 부른 "회의"로
 * 덮인다.
 *
 * <p>{@code recurrence}를 열거형이 아니라 문자열로 받는 이유는 {@link InterpretedSchedule}의
 * {@code action}과 같다.
 */
public record InterpretedNewSchedule(
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        Boolean allDay,
        String location,
        String description,
        String recurrence,
        OffsetDateTime recurrenceEndAt) {}
