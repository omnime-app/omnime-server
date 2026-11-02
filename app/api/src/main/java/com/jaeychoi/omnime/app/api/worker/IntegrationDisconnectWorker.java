package com.jaeychoi.omnime.app.api.worker;

import java.time.Duration;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.integration.connection.DisconnectIntegration;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectLock;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 모임 수명(모임장 넘기기·종료·완전 삭제)이 해제 요청을 적은 연동을 마친다 — 제공자 쪽 구독 해제, 토큰 폐기, 줄 지우기(2026-10-05 연동
 * 모임 서버 설계 11절). 요청을 적은 커밋 뒤에 바로 한 번 하고, 놓친 것을 이 작업이 1분마다 100개씩 줍는다.
 *
 * <p><b>여러 대가 떠 있어도 한 회차에 한 대만 돈다.</b> 잠금을 못 잡으면 이번 회차를 거른다. 겹쳐 돌아도 줄마다 다시 읽고 지우므로
 * 틀리지는 않는다. 제공자가 계속 실패해도 사용자에게 보이는 것은 같다 — 해제 요청이 적힌 순간 이미 읽지 않고 한도·목록에서 빠진다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class IntegrationDisconnectWorker {

    static final Duration LOCK_TTL = Duration.ofMinutes(5);

    private final DisconnectIntegration disconnectIntegration;
    private final IntegrationDisconnectLock lock;

    @Value("${integration.disconnect.batch-size}")
    private int batchSize;

    @Scheduled(fixedDelayString = "${integration.disconnect.interval}")
    void completeRequested() {
        Optional<String> token;
        try {
            token = lock.tryAcquire(LOCK_TTL);
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("integration disconnect skipped, lock unavailable: {}", failure.toString());
            return;
        }
        if (token.isEmpty()) {
            WorkerRun.skippedLock();
            return;
        }
        try {
            int done = disconnectIntegration.completeRequested(batchSize);
            WorkerRun.processed(done);
            if (done > 0) {
                log.info("integration disconnect completed {} connection(s)", done);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("integration disconnect failed: {}", failure.toString(), failure);
        } finally {
            try {
                lock.release(token.get());
            } catch (RuntimeException failure) {
                // 못 풀어도 수명이 지나면 풀린다. 다음 회차가 조금 늦어질 뿐이다.
                log.warn("integration disconnect lock was not released: {}", failure.toString());
            }
        }
    }
}
