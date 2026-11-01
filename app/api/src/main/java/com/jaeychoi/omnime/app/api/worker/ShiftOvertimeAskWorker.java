package com.jaeychoi.omnime.app.api.worker;

import java.time.Duration;
import java.util.Optional;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.ShiftOvertimeProperties;
import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.schedule.overtime.AskShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAskLock;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 근무가 끝나면 "연장 근무를 했나요?"를 근무마다 한 번 묻는다({@link AskShiftOvertimes}, 연장 기획 Q1).
 *
 * <p><b>여러 대가 떠 있어도 한 회차에 한 대만 돈다.</b> 잠금을 못 잡으면 이번 회차를 거른다. 잠금이 수명을 넘겨 풀려 두 대가 겹쳐도 근무
 * × 사람 줄을 먼저 넣은 쪽만 보내므로 같은 알림이 두 번 가지 않는다. 재시도 큐는 없다 — 상태 줄과 알림 열쇠가 같은 알림을 막는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ShiftOvertimeAskWorker {

    /** 한 회차가 걸리는 시간보다 넉넉히. 넘기면 다음 회차가 겹쳐 돌 뿐 틀리지는 않는다. */
    static final Duration LOCK_TTL = Duration.ofMinutes(10);

    private final AskShiftOvertimes asks;
    private final ShiftOvertimeAskLock lock;
    private final ShiftOvertimeProperties properties;

    @Scheduled(fixedDelayString = "${schedule.shift-overtime-ask.interval}")
    void askDue() {
        Optional<String> token;
        try {
            token = lock.tryAcquire(LOCK_TTL);
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("shift overtime asks skipped, lock unavailable: {}", failure.toString());
            return;
        }
        if (token.isEmpty()) {
            WorkerRun.skippedLock();
            return;
        }
        try {
            int asked = asks.askDue(properties.batchSize());
            WorkerRun.processed(asked);
            if (asked > 0) {
                log.info("shift overtime asked {} shifts", asked);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("shift overtime asks failed: {}", failure.toString(), failure);
        } finally {
            release(token.get());
        }
    }

    private void release(String token) {
        try {
            lock.release(token);
        } catch (RuntimeException failure) {
            // 못 풀어도 수명이 지나면 풀린다. 다음 회차가 조금 늦어질 뿐이다.
            log.warn("shift overtime ask lock was not released: {}", failure.toString());
        }
    }
}
