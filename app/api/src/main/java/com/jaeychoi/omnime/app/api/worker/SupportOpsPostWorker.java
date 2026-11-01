package com.jaeychoi.omnime.app.api.worker;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.support.ops.PostSupportCase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 사람을 기다리는 문의·신고 건을 운영 채널에 올린다. 분산 락이 없다 — 집기가 {@code FOR UPDATE SKIP LOCKED}라 여러 대가 함께 돌아도
 * 서로 다른 건을 집고, 집는 순간 시도를 적으므로 한 건은 한 번만 올라간다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SupportOpsPostWorker {

    static final int BATCH = 10;

    private final PostSupportCase post;

    @Scheduled(fixedDelayString = "${support.ops-post-interval:15s}")
    void post() {
        try {
            int posted = post.postWaiting(BATCH);
            WorkerRun.processed(posted);
            if (posted > 0) {
                log.info("support ops posted {} cases", posted);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("support ops posting failed: {}", failure.toString(), failure);
        }
    }
}
