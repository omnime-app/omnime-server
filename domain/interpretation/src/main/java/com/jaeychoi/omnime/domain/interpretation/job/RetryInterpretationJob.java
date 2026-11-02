package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.UserCorrection;
import com.jaeychoi.omnime.support.common.AfterCommit;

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
 * "이건 다음 주 회의야"처럼 한 줄 보태는 것이 재시도를 의미 있게 만든다. 원문은 고치지 않고 <b>새 말 하나로</b>
 * 뒤에 붙인다 — 메신저에서 온 원문까지 고쳐 버리면 "실제로 온 메시지"라는 기록의 의미가 흐려지고, 원문에 이어 붙이면
 * 덧붙인 한 줄이 원문을 보낸 때를 기준으로 읽힌다.
 *
 * <p>덧붙일 때 {@link UserCorrection}의 표식을 단다. 표식 없이 이어붙이면 모델에게는 입력이 조금
 * 길어진 것일 뿐이라 같은 오독이 그대로 되풀이된다.
 *
 * <p><b>새 잡을 만든다.</b> 원본을 되돌리면 "다시 시도했다"는 사실이 기록에서 사라진다. 무엇의
 * 재시도인지는 {@code retriedFromJobId}가 잇는다.
 *
 * <p><b>한 요청은 한 번만 다시 보낼 수 있다.</b> 같은 원본을 여러 번 눌러 부채꼴로 퍼지는 것도,
 * 재시도를 다시 재시도해 사슬로 늘어나는 것도 막는다.
 *
 * <p>한때 <b>보충 설명을 적으면 사슬을 이어갈 수 있게</b> 열어 둔 적이 있다. 한 줄을 손으로 써 넣는
 * 것은 새 입력이라는 이유였다. 그런데 사용자에게 "다시 시도"는 <b>두 번째 기회</b>이지 몇 번째인지
 * 세어 가며 쓰는 것이 아니다 — 세 번째, 네 번째가 되는 순간 그것은 같은 요청을 계속 붙들고 있는
 * 것이고, 새로 쓰는 편이 빠르고 결과도 낫다.
 *
 * <p><b>화면 둘이 다른 말을 하던 것도 그 때문이었다.</b> 기록은 재시도한 요청을 다시 보내지 못하게
 * 막고 있었는데 제안 카드는 열어 두어, 같은 "다시 보내기"가 어디서 눌렀는지에 따라 되고 안 됐다.
 *
 * <p><b>원본이 남긴 제안은 여기서 건드리지 않는다.</b> 재시도가 결과를 낸 뒤에
 * {@link SupersedeRetriedProposals}가 거둔다 — 이유는 그쪽에 적어 뒀다.
 */
@RequiredArgsConstructor
public class RetryInterpretationJob {

    private final InterpretationJobRepository jobs;
    private final InterpretationJobQueue queue;
    private final AfterCommit afterCommit;

    /**
     * 월 상한을 여기서도 본다. <b>재시도는 모델을 새로 부른다</b> — 원본이 이미 한 번 셌다고 해서
     * 두 번째 호출이 공짜가 되지는 않는다.
     *
     * <p>이것을 빠뜨리면 한도를 다 쓴 사용자가 재시도만으로 계속 모델을 부를 수 있다. 만들어진 잡은
     * 세어지므로 <b>다음 달 한도를 먹으면서 이번 달 상한은 통과하는</b> 이상한 상태가 된다.
     */
    private final InterpretationQuota quota;

    private final Clock clock;

    public InterpretationJob retry(UUID userId, UUID jobId, String additionalText) {
        InterpretationJob original =
                jobs.findByIdAndUserId(jobId, userId).orElseThrow(() -> new InterpretationJobNotFoundException(jobId));
        if (!original.status().terminal()
                // 재시도를 다시 재시도하지 않는다. "다시 시도"는 두 번째 기회이지 세어 가며 쓰는
                // 것이 아니고, 세 번째가 되면 같은 요청을 붙들고 있는 것이라 새로 쓰는 편이 낫다.
                || original.retriedFromJobId() != null
                // 같은 잡을 두 번 재시도하지도 못한다. 깊이도 폭도 막는다.
                || !jobs.findAlreadyRetried(userId, List.of(jobId)).isEmpty()) {
            throw new InterpretationJobNotRetryableException(jobId, original.status());
        }
        // 이어 찾기를 다시 보내면 같은 앞 요청을 잇는다. 그 앞 요청을 이은 것이 이미 살아 있으면(원본이 실패가 아니거나, 실패 뒤 다시 눌렀으면) 이을
        // 수 없다 — 한도를 깎기 전에 막는다. 동시에 온 둘은 유일 색인이 막는다.
        if (original.continuation() && jobs.hasContinuation(original.continuesRequestId())) {
            throw new InterpretationContinuationException(
                    original.continuesRequestId(), InterpretationContinuationException.Reason.ALREADY_CONTINUED);
        }
        // 한도 검사와 저장을 한 번에 한다. 갈라 놓으면 그 사이에 끼어든 재시도가 상한을 지나간다.
        //
        // **원본당 재시도가 하나뿐이라는 것도 여기서 지켜진다.** 위의 findAlreadyRetried는 방금 읽은
        // 값을 보는 것이라 동시에 온 여덟을 모두 통과시켰고, 그때마다 잡이 여덟 개 만들어져 모델을
        // 여덟 번 불렀다 -- 그대로 돈이다. 판정은 재시도 링크의 부분 유니크 인덱스가 하고, 진 요청은
        // InterpretationJobNotRetryableException으로 돌아온다.
        InterpretationJob retry = quota.saveIfRemaining(
                        userId, InterpretationJob.retryOf(original, additionalText, clock.instant()))
                .orElseThrow(quota::exhausted);
        // **원본을 여기서 거두지 않는다.** 재시도가 결과를 낼지 아직 모른다 — 빈손으로 끝나면
        // 사용자에게는 원본도 없고 새 제안도 없는 막다른 길만 남는다. 거두는 일은 재시도가 실제로
        // 제안을 낳은 뒤에 RunInterpretationJob이 한다.
        afterCommit.run(() -> queue.enqueue(retry.id()));
        return retry;
    }
}
