package com.jaeychoi.omnime.domain.admin.queue;

/**
 * 해석 잡 큐 목록이 거를 수 있는 상태. 기다리는 것과 도는 것뿐이다 — 둘만 부분 색인({@code idx_interpretation_jobs_queued})에 들어 있고, 끝난
 * 잡은 큐가 아니라 실패 목록({@link InterpretationFailures})에서 본다. 이름은 {@code domain:interpretation}의 상태 이름 그대로다.
 */
public enum InterpretationQueueStatus {
    PENDING,
    RUNNING
}
