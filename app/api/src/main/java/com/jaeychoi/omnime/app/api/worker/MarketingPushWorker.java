package com.jaeychoi.omnime.app.api.worker;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.admin.marketing.DeliverMarketingPushes;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 접수된 광고성 푸시를 뒤에서 나눠 보낸다. 관리 화면의 보내기 요청은 받는 사람을 적어 두고 곧바로 돌아오고, 실제
 * 발송은 여기서 일어난다.
 *
 * <p>한 회차에 묶음을 몇 번까지 돈다. 남은 사람이 많아도 다음 회차가 이어 가므로 한 회차가 끝없이 붙잡고 있지 않는다.
 *
 * <p><b>분산 락이 없다.</b> 가져가기가 {@code FOR UPDATE SKIP LOCKED}라 여러 대가 함께 돌면 서로 다른 사람을 가져가고,
 * 그래도 겹친 한 통은 발송 원장이 막는다.
 *
 * <p>{@code @EnableScheduling}은 {@link InterpretationWorker}에 붙어 있다. 워커를 끄면 이 주기 실행도 함께 꺼진다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MarketingPushWorker {

    private final DeliverMarketingPushes deliverMarketingPushes;

    @Value("${admin.marketing-push.batches-per-run}")
    private int batchesPerRun;

    /**
     * 실패를 여기서 잡는다. {@code RuntimeException}만 잡으면 {@code Error} 하나에 이 자리가 조용히 멈춘다 — 스케줄러는
     * 다음 회차를 돌리지만 무엇이 멈췄는지는 우리가 남겨야 한다.
     */
    @Scheduled(fixedDelayString = "${admin.marketing-push.deliver-interval}")
    void deliver() {
        try {
            int sent = 0;
            for (int run = 0; run < batchesPerRun; run++) {
                int taken = deliverMarketingPushes.deliverNextBatch();
                sent += taken;
                if (taken < deliverMarketingPushes.batchSize()) {
                    break;
                }
            }
            WorkerRun.processed(sent);
            if (sent > 0) {
                log.info("marketing push worker handled {} recipient(s)", sent);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("marketing push delivery failed: {}", failure.toString(), failure);
        }
    }
}
