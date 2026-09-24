package com.jaeychoi.omnime.app.api.worker;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.ScheduleMatchBackfill;

import lombok.extern.slf4j.Slf4j;

/**
 * 의미 벡터가 없는 일정을 주기적으로 채운다. 이 기능 전에 있던 일정 전부, 커밋 뒤 뜨기가 놓친 것, 임베딩 모델을 바꾼
 * 뒤의 전부가 여기서 채워진다.
 *
 * <p><b>여러 번 돌려도 같다.</b> 채운 것은 다시 걸리지 않고, 할 일이 없으면 조회 한 번으로 끝난다. 여러 대로 늘리면 같은
 * 일정을 두 대가 뜰 수 있지만 저장이 덮어쓰기라 결과는 같다 — 잃는 것은 CPU뿐이다.
 *
 * <p>{@code @EnableScheduling}은 {@link InterpretationWorker}에 붙어 있다. 워커를 끄면 이것도 꺼진다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ScheduleMatchBackfillWorker {

    private final ScheduleMatchBackfill backfill;
    private final int batchSize;
    private final int maxBatches;

    ScheduleMatchBackfillWorker(
            ScheduleMatchBackfill backfill,
            @Value("${interpretation.target-matching.meaning.backfill-batch-size}") int batchSize,
            @Value("${interpretation.target-matching.meaning.backfill-max-batches}") int maxBatches) {
        this.backfill = backfill;
        this.batchSize = batchSize;
        this.maxBatches = maxBatches;
    }

    @Scheduled(
            initialDelayString = "${interpretation.target-matching.meaning.backfill-initial-delay}",
            fixedDelayString = "${interpretation.target-matching.meaning.backfill-interval}")
    void fillMissing() {
        try {
            int filled = backfill.fillMissing(batchSize, maxBatches);
            if (filled > 0) {
                log.info("schedule match vectors filled: {}", filled);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            log.warn("schedule match vector backfill failed: {}", failure.toString(), failure);
        }
    }
}
