package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 앱이 결과를 되묻는 경로. SSE가 있어도 폴백으로 필요하다. */
@RequiredArgsConstructor
public class GetInterpretationJob {

    private final InterpretationJobRepository jobs;

    /** 남의 잡이면 존재하지 않는 것과 같게 다룬다. */
    public InterpretationJob get(UUID userId, UUID jobId) {
        return jobs.findByIdAndUserId(jobId, userId).orElseThrow(() -> new InterpretationJobNotFoundException(jobId));
    }
}
