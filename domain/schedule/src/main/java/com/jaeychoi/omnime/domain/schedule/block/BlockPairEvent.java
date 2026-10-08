package com.jaeychoi.omnime.domain.schedule.block;

import java.time.Instant;
import java.util.UUID;

/**
 * 둘이 함께하기로 확정된 앞으로의 일정 하나. 반복 일정은 한 줄이다.
 *
 * @param nextStartAt 아직 시작하지 않은 첫 회차의 시작
 * @param remainingCount 앞으로 남은 회차 수 — 한 번뿐이면 1, 끝이 없는 반복이면 {@code null}. 끝이 있는 반복은 앞으로 400일 안의 회차까지
 *     센다
 * @param teamId 모임 일정이면 그 모임
 */
public record BlockPairEvent(
        UUID scheduleId,
        String title,
        Instant nextStartAt,
        boolean allDay,
        boolean recurring,
        Integer remainingCount,
        UUID teamId) {}
