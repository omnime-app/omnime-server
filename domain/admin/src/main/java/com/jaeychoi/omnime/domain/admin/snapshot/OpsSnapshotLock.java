package com.jaeychoi.omnime.domain.admin.snapshot;

import java.time.Duration;
import java.util.Optional;

/**
 * 수집 한 회차를 여러 대 중 한 대만 돌게 한다. 다른 정기 작업 잠금과 같은 {@code SET NX PX}이지만 <b>풀지 않는다</b> — 수명을 주기보다 조금 짧게 걸어
 * 두면 그 창 안에서는 다른 대가 수집하지 않으므로, 대 수가 늘어도 수집은 주기마다 한 번이다.
 */
public interface OpsSnapshotLock {

    Optional<String> tryAcquire(Duration ttl);
}
