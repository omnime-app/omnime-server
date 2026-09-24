package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 일정의 회차 하나. 반복하지 않는 일정은 자기 자신이 유일한 회차다(며칠째 기념일은 회차마다 하나씩).
 *
 * @param startAt 이 회차의 시작. 계열의 시작과 같은 벽시계 시각이다 — 매주 월요일 10시 회의의 회차는 그 월요일 10시다
 * @param endAt 이 회차의 끝. 계열과 같은 길이다. 끝이 없는 일정이면 시작과 같다
 * @param date 이 회차가 시작하는 날(보는 사람의 시간대)
 */
public record ScheduleOccurrence(Schedule schedule, OffsetDateTime startAt, OffsetDateTime endAt, LocalDate date) {}
