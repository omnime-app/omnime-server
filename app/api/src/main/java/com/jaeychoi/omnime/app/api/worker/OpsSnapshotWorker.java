package com.jaeychoi.omnime.app.api.worker;

import java.time.Duration;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.admin.snapshot.CollectOpsSnapshot;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshotLock;

import lombok.extern.slf4j.Slf4j;

/**
 * 운영 상태판 한 장을 주기(기본 30초)마다 만든다({@link CollectOpsSnapshot}, 관리 콘솔 개편 5-1).
 *
 * <p><b>여러 대가 떠 있어도 주기마다 한 대만 만든다.</b> 잠금의 수명을 주기보다 조금 짧게 걸고 풀지 않는다 — 그 창 안에서는 다른 대가 잡지 못하므로
 * 대 수가 늘어도 Redis·DB에 닿는 수는 주기마다 한 번이다. 잠금을 못 잡으면(다른 대 몫이거나 Redis가 죽음) 이번 회차를 거른다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OpsSnapshotWorker {

    /** 주기와 잠금 수명 사이의 여유. 이만큼 일찍 풀려야 같은 대의 다음 회차가 제때 잡는다. */
    static final Duration LOCK_MARGIN = Duration.ofSeconds(2);

    private final CollectOpsSnapshot collect;
    private final OpsSnapshotLock lock;
    private final Duration lockTtl;

    OpsSnapshotWorker(
            CollectOpsSnapshot collect,
            OpsSnapshotLock lock,
            @Value("${admin.ops-snapshot.interval}") Duration interval) {
        this.collect = collect;
        this.lock = lock;
        this.lockTtl = lockTtl(interval);
    }

    static Duration lockTtl(Duration interval) {
        Duration ttl = interval.minus(LOCK_MARGIN);
        return ttl.compareTo(Duration.ofSeconds(1)) < 0 ? Duration.ofSeconds(1) : ttl;
    }

    @Scheduled(fixedRateString = "${admin.ops-snapshot.interval}")
    void collect() {
        Optional<String> token;
        try {
            token = lock.tryAcquire(lockTtl);
        } catch (RuntimeException failure) {
            log.warn("ops snapshot skipped, lock unavailable: {}", failure.toString());
            return;
        }
        if (token.isEmpty()) {
            return;
        }
        try {
            collect.collect();
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            log.warn("ops snapshot failed: {}", failure.toString(), failure);
        }
    }
}
