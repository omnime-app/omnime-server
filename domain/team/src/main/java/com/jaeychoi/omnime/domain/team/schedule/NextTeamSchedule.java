package com.jaeychoi.omnime.domain.team.schedule;

import java.time.Instant;
import java.util.UUID;

/**
 * 모임의 다음 일정 한 회차. 반복 일정이면 그 회차의 모습(옮긴 시각·바꾼 이름)이다.
 *
 * @param endAt 이 회차의 끝. 끝이 없는 일정이면 시작과 같다
 * @param categoryType 일정의 성격 이름({@code PLAIN}·{@code ANNIVERSARY} 등). 성격은 일정 쪽 규칙이라 이 모듈은 이름만 옮긴다
 */
public record NextTeamSchedule(
        UUID scheduleId, String title, Instant startAt, Instant endAt, boolean allDay, String categoryType) {}
