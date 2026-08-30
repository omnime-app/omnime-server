package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 해석할 입력을 잡으로 남기고 대기열에 싣는다. 여기까지가 요청 안에서 하는 일의 전부다.
 *
 * <p><b>먼저 저장하고 그다음 싣는다.</b> 순서를 뒤집으면 워커가 아직 존재하지 않는 잡을 꺼낸다.
 * 반대로 저장 뒤 발행이 실패하면 {@code PENDING}으로 남고 복구 스윕이 다시 싣는다 — 그래서 이 순서만
 * 유실이 없다.
 */
@RequiredArgsConstructor
public class EnqueueInterpretation {

    private final InterpretationJobRepository jobs;
    private final InterpretationJobQueue queue;
    private final Clock clock;

    /** 앱에서 곧바로 들어온 입력. */
    public InterpretationJob enqueueDirect(UUID userId, String text, List<String> objectKeys) {
        InterpretationJob job = jobs.save(InterpretationJob.direct(userId, text, objectKeys, clock.instant()));
        queue.enqueue(job.id());
        return job;
    }

    /**
     * 연동한 메신저에서 받아 둔 메시지 하나. 이미 그 메시지로 만든 잡이 있으면 빈 값이다 — 제공자의
     * 재전송이 같은 메시지를 두 번 해석하게 두지 않는다.
     */
    public Optional<InterpretationJob> enqueueReceivedMessage(
            UUID userId, String providerKey, String text, UUID sourceMessageId) {
        Optional<InterpretationJob> job = jobs.saveIfAbsent(
                InterpretationJob.fromReceivedMessage(userId, providerKey, text, sourceMessageId, clock.instant()));
        job.ifPresent(saved -> queue.enqueue(saved.id()));
        return job;
    }
}
