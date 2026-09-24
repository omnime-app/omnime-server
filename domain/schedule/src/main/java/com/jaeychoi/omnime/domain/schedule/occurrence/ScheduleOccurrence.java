package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 일정의 회차 하나. 반복하지 않는 일정은 자기 자신이 유일한 회차다(며칠째 기념일은 회차마다 하나씩).
 *
 * @param startAt 이 회차의 시작. 계열의 시작과 같은 벽시계 시각이다 — 매주 월요일 10시 회의의 회차는 그 월요일 10시다.
 *     옮긴 회차는 옮긴 순간이다
 * @param endAt 이 회차의 끝. 계열과 같은 길이다(옮긴 회차는 자기 끝). 끝이 없는 일정이면 시작과 같다
 * @param date 이 회차가 시작하는 날(보는 사람의 시간대)
 * @param originalDate 이 회차의 원래 날짜 — 회차 예외·완료 기록·하위 작업 체크의 키다. 옮기지 않았으면 {@code date}와 같다
 * @param allDay 이 회차가 종일인가. 옮긴 회차는 계열과 다를 수 있다
 * @param title 이 회차의 이름. 이 회차만 바꾼 이름이 없으면 계열의 이름이다
 * @param location 이 회차의 장소. 이 회차만 바꾼 장소가 없으면 계열의 장소다
 * @param moved 다른 시각으로 옮긴 회차인가
 * @param overridden 예외가 있는가(옮김·이름·장소 중 하나라도)
 */
public record ScheduleOccurrence(
        Schedule schedule,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        LocalDate date,
        LocalDate originalDate,
        boolean allDay,
        String title,
        String location,
        boolean moved,
        boolean overridden) {

    /** 규칙 그대로의 회차. */
    public ScheduleOccurrence(Schedule schedule, OffsetDateTime startAt, OffsetDateTime endAt, LocalDate date) {
        this(
                schedule,
                startAt,
                endAt,
                date,
                date,
                schedule.allDay(),
                schedule.title(),
                schedule.location(),
                false,
                false);
    }
}
