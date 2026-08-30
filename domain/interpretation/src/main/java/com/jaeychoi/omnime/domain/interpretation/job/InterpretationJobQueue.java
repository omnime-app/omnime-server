package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * 해석 잡을 워커에게 넘기는 대기열.
 *
 * <p><b>잡 id만 싣는다.</b> 큐는 휘발성이고 본문은 {@link InterpretationJobRepository}에 있다. 본문을
 * 큐에 넣으면 큐가 두 번째 저장소가 되고, 둘이 어긋났을 때 어느 쪽이 맞는지 정할 방법이 없다.
 *
 * <p>같은 잡 id가 두 번 실려도 문제가 되지 않는다 — 실제 처리 자격은 {@link
 * InterpretationJobRepository#claim} 하나가 정한다.
 */
public interface InterpretationJobQueue {

    void enqueue(UUID jobId);

    /** 잡 하나를 꺼낸다. {@code timeout} 동안 아무것도 없으면 빈 값이다. */
    Optional<UUID> poll(Duration timeout);
}
