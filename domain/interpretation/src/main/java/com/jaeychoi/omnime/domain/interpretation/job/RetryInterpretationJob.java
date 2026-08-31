package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 실패한 요청을 사용자가 다시 보낸다.
 *
 * <p><b>새 잡을 만든다.</b> 실패한 잡을 되돌리면 "실패했다가 다시 시도했다"는 사실이 기록에서 사라져,
 * 사용자가 방금 누른 그 행위의 자취가 남지 않는다.
 *
 * <p><b>실패한 것만 다시 보낸다.</b> {@code NO_SCHEDULE}은 실패가 아니라 입력에 일정이 없었다는
 * 뜻이라 다시 돌려도 같은 답이 나온다 — 사용자에게 필요한 것은 재시도가 아니라 무엇을 고쳐야 하는지다.
 * 아직 끝나지 않은 잡도 다시 보낼 이유가 없다.
 *
 * <p><b>사용자가 직접 넣은 것만 다시 보낸다.</b> 메신저에서 받은 메시지는 원본 메시지마다 잡이 하나라는
 * 유니크 제약이 걸려 있어 두 번째 잡이 만들어지지 않고, 애초에 사용자가 보낸 요청도 아니다.
 */
@RequiredArgsConstructor
public class RetryInterpretationJob {

    private final InterpretationJobRepository jobs;
    private final EnqueueInterpretation enqueue;

    public InterpretationJob retry(UUID userId, UUID jobId) {
        InterpretationJob failed =
                jobs.findByIdAndUserId(jobId, userId).orElseThrow(() -> new InterpretationJobNotFoundException(jobId));
        if (failed.status() != InterpretationJobStatus.FAILED) {
            throw new InterpretationJobNotRetryableException(jobId, failed.status());
        }
        if (failed.sourceMessageId() != null) {
            throw new InterpretationJobNotRetryableException(jobId, failed.status());
        }
        return enqueue.enqueueDirect(userId, failed.inputText(), failed.inputObjectKeys());
    }
}
