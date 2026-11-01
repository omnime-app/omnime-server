package com.jaeychoi.omnime.app.api.worker;

import java.util.concurrent.TimeUnit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.admin.worker.PruneWorkerRunFailures;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 워커 표의 실패 이력을 7일만 둔다({@link PruneWorkerRunFailures}). 한 문장 DELETE라 여러 대가 겹쳐 돌아도 안전해 잠금이 없다. 주기는 바꿀 일이 없어
 * 설정으로 빼지 않는다 — 몇 시간 늦게 지워도 이력이 조금 더 남을 뿐이다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class WorkerRunFailureRetentionWorker {

    private final PruneWorkerRunFailures prune;

    @Scheduled(fixedDelay = 6, initialDelay = 1, timeUnit = TimeUnit.HOURS)
    void forgetOldFailures() {
        try {
            int deleted = prune.prune();
            WorkerRun.processed(deleted);
            if (deleted > 0) {
                log.info("worker run history forgot {} old failure(s)", deleted);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("worker run history prune failed: {}", failure.toString());
        }
    }
}
