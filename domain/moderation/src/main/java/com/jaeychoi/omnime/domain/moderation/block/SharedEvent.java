package com.jaeychoi.omnime.domain.moderation.block;

import java.time.Instant;
import java.util.UUID;

/**
 * 둘이 함께하기로 확정된 앞으로의 일정 하나(S1·S2·S7). 반복 일정은 한 줄이다 — 고르면 앞으로의 회차 전부다.
 *
 * @param nextStartAt 아직 시작하지 않은 첫 회차의 시작
 * @param remainingCount 앞으로 남은 회차 수. 한 번뿐인 일정은 1, 끝이 없는 반복이면 비어 있다({@code null})
 * @param teamId 모임 일정이면 그 모임, 공유 일정이면 비어 있다
 */
public record SharedEvent(
        UUID scheduleId,
        String title,
        Instant nextStartAt,
        boolean allDay,
        boolean recurring,
        Integer remainingCount,
        UUID teamId,
        String teamName) {}
