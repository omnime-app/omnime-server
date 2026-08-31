package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 사용자가 요청을 다시 보낸다.
 *
 * <p><b>실패한 것만 다시 보내는 것이 아니다.</b> 더 흔한 경우는 AI가 무언가를 찾긴 했는데 사용자가
 * 의도한 일정이 아닌 것이다 — "이걸 그렇게 읽었다고?" 실패로만 재시도를 열면 그 흔한 경우에 사용자가
 * 할 수 있는 일이 없다. 그래서 끝난 요청이면 결과와 무관하게 다시 보낼 수 있다.
 *
 * <p><b>아직 끝나지 않은 요청은 대상이 아니다.</b> 결과가 나오지도 않았는데 다시 보내면 같은 입력으로
 * AI를 두 번 부르게 되고, 사용자가 무엇을 고쳐 말할지 판단할 근거도 아직 없다.
 *
 * <p><b>보충 설명을 덧붙일 수 있다.</b> 같은 입력을 그대로 다시 보내면 대체로 같은 답이 온다. 사용자가
 * "이건 다음 주 회의야"처럼 한 줄 보태는 것이 재시도를 의미 있게 만든다. 원문은 고치지 않고 뒤에
 * 덧붙인다 — 메신저에서 온 원문까지 고쳐 버리면 "실제로 온 메시지"라는 기록의 의미가 흐려진다.
 *
 * <p><b>새 잡을 만든다.</b> 원본을 되돌리면 "다시 시도했다"는 사실이 기록에서 사라진다. 무엇의
 * 재시도인지는 {@code retriedFromJobId}가 잇는다.
 *
 * <p><b>요청 하나당 한 번뿐이고, 재시도한 것은 다시 재시도하지 못한다.</b> 두 규칙이 함께 있어야
 * 사슬이 끊긴다 — 한쪽만 두면 재시도의 재시도로, 또는 같은 원본을 여러 번 눌러 AI 호출이 무한히
 * 늘어난다. 두 번째로 고쳐 말하고 싶으면 새 요청을 보내는 것이 맞다.
 */
@RequiredArgsConstructor
public class RetryInterpretationJob {

    private final InterpretationJobRepository jobs;
    private final InterpretationJobQueue queue;
    private final Clock clock;

    public InterpretationJob retry(UUID userId, UUID jobId, String additionalText) {
        InterpretationJob original =
                jobs.findByIdAndUserId(jobId, userId).orElseThrow(() -> new InterpretationJobNotFoundException(jobId));
        if (!original.status().terminal()
                || original.retriedFromJobId() != null
                || !jobs.findAlreadyRetried(userId, List.of(jobId)).isEmpty()) {
            throw new InterpretationJobNotRetryableException(jobId, original.status());
        }
        InterpretationJob retry = jobs.save(InterpretationJob.retryOf(
                original, combine(original.inputText(), additionalText), original.inputObjectKeys(), clock.instant()));
        queue.enqueue(retry.id());
        return retry;
    }

    /** 원문이 없는 사진 요청에는 보충 설명만 남는다. 둘 다 없으면 원문 그대로다. */
    private static String combine(String original, String additional) {
        if (additional == null || additional.isBlank()) {
            return original;
        }
        return original == null || original.isBlank() ? additional : original + "\n\n" + additional;
    }
}
