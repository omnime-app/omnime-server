package com.jaeychoi.omnime.app.api.worker;

import java.time.Duration;
import java.util.Optional;
import java.util.function.IntSupplier;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.user.account.AnonymizeWithdrawnUsers;
import com.jaeychoi.omnime.domain.user.account.PurgeWithdrawnUsers;
import com.jaeychoi.omnime.domain.user.account.WithdrawnUserCleanupLock;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 탈퇴한 계정을 두 단계로 정리한다. 유예가 끝나면 계정 정보를 지우고({@link AnonymizeWithdrawnUsers}),
 * 보관 기간이 끝나면 남겨 둔 일정·메시지 기록까지 모두 지운다({@link PurgeWithdrawnUsers}).
 *
 * <p><b>여러 대가 떠 있어도 한 회차에 한 대만 돈다.</b> 잠금을 못 잡으면 이번 회차를 거른다. 잠금이
 * 수명을 넘겨 풀려 두 대가 겹쳐도 두 단계 모두 계정마다 한 번만 통과하므로 안전하다.
 *
 * <p>한 단계가 실패해도 다른 단계는 돈다. 잠금 수명은 한 회차가 걸리는 시간보다 넉넉히 잡는다. 회차가
 * 수명을 넘기면 다음 회차가 겹쳐 돌 뿐 틀리지는 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class WithdrawnUserCleanupWorker {

    private static final Duration LOCK_TTL = Duration.ofMinutes(10);

    private final AnonymizeWithdrawnUsers anonymizeWithdrawnUsers;
    private final PurgeWithdrawnUsers purgeWithdrawnUsers;
    private final WithdrawnUserCleanupLock lock;

    @Value("${account.withdrawal.cleanup-batch-size}")
    private int batchSize;

    @Scheduled(fixedDelayString = "${account.withdrawal.cleanup-interval}")
    void cleanUp() {
        Optional<String> token;
        try {
            token = lock.tryAcquire(LOCK_TTL);
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("withdrawn user cleanup skipped, lock unavailable: {}", failure.toString());
            return;
        }
        if (token.isEmpty()) {
            WorkerRun.skippedLock();
            return;
        }

        try {
            run("anonymized", () -> anonymizeWithdrawnUsers.anonymizeDue(batchSize));
            run("purged", () -> purgeWithdrawnUsers.purgeDue(batchSize));
        } finally {
            release(token.get());
        }
    }

    private void run(String outcome, IntSupplier step) {
        try {
            int count = step.getAsInt();
            WorkerRun.processed(count);
            if (count > 0) {
                log.info("{} {} withdrawn users", outcome, count);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("withdrawn user cleanup failed before {}: {}", outcome, failure.toString(), failure);
        }
    }

    private void release(String token) {
        try {
            lock.release(token);
        } catch (RuntimeException failure) {
            // 못 풀어도 수명이 지나면 풀린다. 다음 회차가 조금 늦어질 뿐이다.
            log.warn("withdrawn user cleanup lock was not released: {}", failure.toString());
        }
    }
}
