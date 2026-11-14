package com.jaeychoi.omnime.app.api.worker;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 못 보낸 알림을 다시 보낸다 — 연결 실패·응답 시간 초과·APNs가 바쁨, 그리고 표를 끊은 뒤 보내기 전에 서버가 죽은 것.
 *
 * <p><b>분산 락이 없다.</b> 한 통을 맡는 일이 발송 기록의 한 문장({@code FOR UPDATE SKIP LOCKED})이라 여러 대가 함께 돌아도 한 통은 한
 * 대만 보낸다. 무엇을 다시 보낼지는 {@link SendPushNotification#retryDue}가 정한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PushRetryWorker {

    private final SendPushNotification push;

    @Value("${push.retry.batch-size}")
    private int batchSize;

    @Scheduled(fixedDelayString = "${push.retry.interval}")
    void retryDue() {
        try {
            int retried = push.retryDue(batchSize);
            if (retried > 0) {
                log.info("retried {} push notifications", retried);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("push retry failed: {}", failure.toString(), failure);
        }
    }
}
