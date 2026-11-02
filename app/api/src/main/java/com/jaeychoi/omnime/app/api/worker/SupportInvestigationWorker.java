package com.jaeychoi.omnime.app.api.worker;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.support.investigate.InvestigateSupportCase;

import lombok.extern.slf4j.Slf4j;

/** 운영자가 [조사]를 누른 건을 조사한다. 조사를 켰을 때만 돈다. 집기가 {@code FOR UPDATE SKIP LOCKED}라 분산 락이 없다. */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "support", name = "investigation-enabled", havingValue = "true")
public class SupportInvestigationWorker {

    static final int BATCH = 2;

    private final InvestigateSupportCase investigate;
    private final Duration staleAfter;

    SupportInvestigationWorker(
            InvestigateSupportCase investigate, @Value("${support.investigation-stale-after:5m}") Duration staleAfter) {
        this.investigate = investigate;
        this.staleAfter = staleAfter;
    }

    @Scheduled(fixedDelayString = "${support.investigation-interval:5s}")
    void investigate() {
        try {
            WorkerRun.processed(investigate.runBatch(BATCH, staleAfter));
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("support investigation batch failed: {}", failure.toString(), failure);
        }
    }
}
