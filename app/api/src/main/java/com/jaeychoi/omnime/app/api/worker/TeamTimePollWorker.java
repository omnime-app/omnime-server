package com.jaeychoi.omnime.app.api.worker;

import java.time.Duration;
import java.util.Optional;
import java.util.function.IntUnaryOperator;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.TeamProperties;
import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollLock;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdvanceTimePolls;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 시간이 시간 투표를 움직이는 일을 회차마다 차례로 돌린다 — 마감 시각이 지난 투표 마감, 첫 후보가 시작한 투표 닫기, 마감 뒤 정하지 않은
 * 투표의 만든 사람에게 하루 한 번 "확정해 주세요"({@link AdvanceTimePolls}).
 *
 * <p><b>여러 대가 떠 있어도 한 회차에 한 대만 돈다.</b> 잠금을 못 잡으면 이번 회차를 거른다. 잠금이 수명을 넘겨 풀려 두 대가 겹쳐도
 * 줄마다 투표 행을 {@code FOR UPDATE SKIP LOCKED}로 잡고 다시 읽으므로 같은 일을 두 번 하지 않는다.
 *
 * <p>한 단계가 실패해도 다른 단계는 돈다. 단계 안에서 투표 하나의 실패는 유스케이스가 삼킨다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TeamTimePollWorker {

    /** 한 회차가 걸리는 시간보다 넉넉히. 넘기면 다음 회차가 겹쳐 돌 뿐 틀리지는 않는다. */
    static final Duration LOCK_TTL = Duration.ofMinutes(10);

    private final AdvanceTimePolls polls;
    private final TeamTimePollLock lock;
    private final TeamProperties team;

    @Scheduled(fixedDelayString = "${team.time-polls.interval}")
    void advance() {
        Optional<String> token;
        try {
            token = lock.tryAcquire(LOCK_TTL);
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("team time polls skipped, lock unavailable: {}", failure.toString());
            return;
        }
        if (token.isEmpty()) {
            WorkerRun.skippedLock();
            return;
        }

        int batchSize = team.timePolls().batchSize();
        try {
            run("closed", polls::closeDue, batchSize);
            run("expired", polls::expireDue, batchSize);
            run("nudged", polls::nudgeDue, batchSize);
        } finally {
            release(token.get());
        }
    }

    private void run(String outcome, IntUnaryOperator step, int batchSize) {
        try {
            int count = step.applyAsInt(batchSize);
            WorkerRun.processed(count);
            if (count > 0) {
                log.info("team time polls {} {} polls", outcome, count);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("team time polls failed before it {} polls: {}", outcome, failure.toString(), failure);
        }
    }

    private void release(String token) {
        try {
            lock.release(token);
        } catch (RuntimeException failure) {
            // 못 풀어도 수명이 지나면 풀린다. 다음 회차가 조금 늦어질 뿐이다.
            log.warn("team time poll lock was not released: {}", failure.toString());
        }
    }
}
