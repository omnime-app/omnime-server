package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.time.Instant;
import java.util.UUID;

/**
 * 함께하는 사람이 체크할 수 있는 자리(체크만 가능·편집 가능)에 있던 기간. 끝이 비어 있으면 지금도 그 자리다.
 *
 * <p>회차는 <b>시작할 때 이미 있었고 끝날 때까지 남아 있던</b> 사람만 센다 — 들어온 사람은 들어온 뒤에 시작하는 회차부터,
 * 나간 사람은 나간 순간 아직 끝나지 않은 회차에서 빠진다(2026-09-26 결정 "그날그날 기록").
 */
public record CheckPeriod(UUID userId, Instant from, Instant to) {

    boolean covers(Instant occurrenceStart, Instant occurrenceEnd) {
        return !from.isAfter(occurrenceStart) && (to == null || !to.isBefore(occurrenceEnd));
    }
}
