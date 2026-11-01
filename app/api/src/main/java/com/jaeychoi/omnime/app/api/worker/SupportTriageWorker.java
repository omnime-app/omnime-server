package com.jaeychoi.omnime.app.api.worker;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.support.triage.TriageSupportCase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 분류 중인 문의·신고를 분류한다. 분류를 켰을 때만 돈다. 분산 락이 없다 — 집기가 {@code FOR UPDATE SKIP LOCKED}라 여러 대가 함께
 * 돌아도 서로 다른 건을 집고, 멈춘 건은 일정 시간 뒤 다시 집힌다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "support", name = "triage-enabled", havingValue = "true")
public class SupportTriageWorker {

    static final int BATCH = 3;

    private final TriageSupportCase triage;

    @Scheduled(fixedDelayString = "${support.triage-interval:5s}")
    void triage() {
        try {
            WorkerRun.processed(triage.runBatch(BATCH));
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("support triage batch failed: {}", failure.toString(), failure);
        }
    }
}
