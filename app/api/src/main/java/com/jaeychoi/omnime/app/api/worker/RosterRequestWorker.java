package com.jaeychoi.omnime.app.api.worker;

import java.time.Duration;
import java.util.Optional;
import java.util.function.IntUnaryOperator;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.RosterProperties;
import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.roster.request.AdvanceRosterRequests;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestLock;
import com.jaeychoi.omnime.domain.roster.swap.ExpireRosterSwaps;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 시간이 근무표를 움직이는 일을 회차마다 차례로 돌린다 — 마감 시각이 지난 근무표 닫기(다듬기로, 모임장에게 알림), 마감까지 하루가 남은
 * 근무표의 "내일 마감돼요"({@link AdvanceRosterRequests}), 마감이 지난 근무 바꾸기 닫기(EXPIRED, "시간이 지나 근무 바꾸기가 닫혔어요.",
 * {@link ExpireRosterSwaps}). 닫기가 먼저다 — 이미 마감이 지난 근무표에 "내일 마감돼요"를 보내지 않는다.
 *
 * <p><b>여러 대가 떠 있어도 한 회차에 한 대만 돈다.</b> 잠금을 못 잡으면 이번 회차를 거른다. 잠금이 수명을 넘겨 풀려 두 대가 겹쳐도
 * 줄마다 근무표 행을 {@code FOR UPDATE SKIP LOCKED}로 잡고 다시 읽으므로 같은 일을 두 번 하지 않는다. 재전송 큐는 없다 — 상태와
 * 알림 열쇠가 같은 알림을 막는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RosterRequestWorker {

    /** 한 회차가 걸리는 시간보다 넉넉히. 넘기면 다음 회차가 겹쳐 돌 뿐 틀리지는 않는다. */
    static final Duration LOCK_TTL = Duration.ofMinutes(10);

    private final AdvanceRosterRequests requests;
    private final ExpireRosterSwaps swaps;
    private final RosterRequestLock lock;
    private final RosterProperties roster;

    @Scheduled(fixedDelayString = "${roster.requests.interval}")
    void advance() {
        Optional<String> token;
        try {
            token = lock.tryAcquire(LOCK_TTL);
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("roster requests skipped, lock unavailable: {}", failure.toString());
            return;
        }
        if (token.isEmpty()) {
            WorkerRun.skippedLock();
            return;
        }

        int batchSize = roster.requests().batchSize();
        try {
            run("closed", requests::closeDue, batchSize);
            run("reminded of the deadline", requests::notifyDue, batchSize);
            expireSwaps(batchSize);
        } finally {
            release(token.get());
        }
    }

    private void run(String outcome, IntUnaryOperator step, int batchSize) {
        try {
            int count = step.applyAsInt(batchSize);
            WorkerRun.processed(count);
            if (count > 0) {
                log.info("roster requests {} {} rosters", outcome, count);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("roster requests failed before it {} rosters: {}", outcome, failure.toString(), failure);
        }
    }

    private void expireSwaps(int batchSize) {
        try {
            int count = swaps.expireDue(batchSize);
            WorkerRun.processed(count);
            if (count > 0) {
                log.info("roster swaps expired {}", count);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("roster swap expiry failed: {}", failure.toString(), failure);
        }
    }

    private void release(String token) {
        try {
            lock.release(token);
        } catch (RuntimeException failure) {
            // 못 풀어도 수명이 지나면 풀린다. 다음 회차가 조금 늦어질 뿐이다.
            log.warn("roster request lock was not released: {}", failure.toString());
        }
    }
}
