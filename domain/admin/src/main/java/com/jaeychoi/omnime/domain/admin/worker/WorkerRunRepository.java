package com.jaeychoi.omnime.domain.admin.worker;

import java.time.Instant;
import java.util.List;

/** 워커 표(지금 한 줄 + 실패 이력). 쓰기는 회차마다 한 번·상주 워커는 30초마다 한 번이다. */
public interface WorkerRunRepository {

    /** 그 워커의 최신 줄을 덮어쓴다. 실패면 실패 이력에도 한 줄. */
    void record(WorkerRunResult result, Instant now);

    /** 상주 워커의 최신 줄을 덮어쓴다. */
    void beat(ResidentBeat beat, Instant now);

    /** 지금 표 전부(이름 차례). */
    List<WorkerRunRow> findAll();

    /** 워커마다 최근 실패 {@code perWorker}개까지(최근 것 먼저). */
    List<WorkerFailure> recentFailures(int perWorker);

    /** 이 시각보다 먼저 끝난 실패 이력을 지운다. 지운 줄 수. */
    int deleteFailuresBefore(Instant threshold);
}
