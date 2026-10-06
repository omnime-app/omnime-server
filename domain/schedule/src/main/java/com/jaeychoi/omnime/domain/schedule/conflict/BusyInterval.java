package com.jaeychoi.omnime.domain.schedule.conflict;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 내 일정이 차지한 구간 하나 {@code [startAt, endAt)} — 칠하기 화면의 "내 일정 빗금". 하루 종일은 그 일정 시간대의 날 전부로 늘려
 * 둔다(겹침과 같은 잼, {@link ConflictSpan}). 길이 없는 일정은 시작 = 끝이다.
 *
 * @param allDay 하루 종일 일정의 회차다
 */
public record BusyInterval(UUID scheduleId, OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {}
