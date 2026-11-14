package com.jaeychoi.omnime.app.api.worker;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 발송 원장에서 오래된 표를 버린다. 지우지 않으면 이 표만 영원히 자란다. <b>끝난 줄(보냄·실패)만</b> 버린다 — 아직 다시 보낼 차례를
 * 기다리는 줄은 만료가 지나 닫힌 뒤에 버린다.
 *
 * <p><b>분산 락이 없다.</b> 여러 대가 함께 돌아도 같은 {@code DELETE}가 겹치는 것뿐이라 결과가 같다 —
 * 잠금을 걸어 얻을 것이 없다.
 *
 * <p>보관 기간이 며칠이면 충분한 이유는 이 표가 막는 것이 <b>같은 순간의 중복</b>이기 때문이다.
 * 발송 시각이 지나고 나면 같은 알림이 다시 나갈 일 자체가 없다. 넉넉히 두는 것은 시계가 어긋난
 * 인스턴스와 늦게 도는 재시도를 위해서다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PushDeliverySweepWorker {

    private final PushDeliveryLedger deliveries;
    private final Clock clock;

    @Value("${push.deliveries.retention}")
    private Duration retention;

    @Scheduled(fixedDelayString = "${push.deliveries.sweep-interval}")
    void forgetOldDeliveries() {
        try {
            deliveries.forgetFinishedBefore(clock.instant().minus(retention));
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("push delivery sweep failed: {}", failure.toString(), failure);
        }
    }
}
