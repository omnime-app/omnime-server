package com.jaeychoi.omnime.domain.admin.worker;

import java.time.Instant;

/** 실패 이력 한 줄(7일 보관). */
public record WorkerFailure(String workerName, Instant startedAt, Instant finishedAt, String errorSummary) {}
