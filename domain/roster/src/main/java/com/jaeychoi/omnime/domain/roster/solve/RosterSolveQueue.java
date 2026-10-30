package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * 계산 대기열 — id만 싣는다. 본문은 DB에 있고, 대기열이 통째로 사라져도 스윕이 상태를 보고 다시 채운다. 처리 자격은 대기열이 아니라 DB의
 * 집기({@link RosterSolveRuns#claim})가 정한다.
 */
public interface RosterSolveQueue {

    void enqueue(UUID runId);

    Optional<UUID> poll(Duration timeout);
}
