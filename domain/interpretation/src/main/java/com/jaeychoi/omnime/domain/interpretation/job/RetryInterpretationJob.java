package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.UserCorrection;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;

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
 * <p>덧붙일 때 {@link UserCorrection}의 표식을 단다. 표식 없이 이어붙이면 모델에게는 입력이 조금
 * 길어진 것일 뿐이라 같은 오독이 그대로 되풀이된다.
 *
 * <p><b>새 잡을 만든다.</b> 원본을 되돌리면 "다시 시도했다"는 사실이 기록에서 사라진다. 무엇의
 * 재시도인지는 {@code retriedFromJobId}가 잇는다.
 *
 * <p><b>한 잡은 한 번만 재시도된다.</b> 같은 원본을 여러 번 눌러 부채꼴로 퍼지는 것을 막는다.
 *
 * <p><b>다만 사슬은 이어갈 수 있다 — 보충 설명을 적었을 때만.</b> 예전에는 재시도한 것을 다시
 * 재시도하지 못하게 막았는데, 그 규칙이 만들어질 때는 보충 설명이 선택이었다. 설명 없이 같은 입력을
 * 다시 보내는 것은 같은 답을 부르는 짓이라 막는 것이 맞았지만, <b>한 줄을 손으로 써 넣는 것은 새
 * 입력이다.</b> 그것까지 막으면 첫 재시도가 빗나갔을 때 사용자가 갈 곳이 없어진다 — 특히 취소는
 * 대신 만들 것도 없어 완전한 막다른 길이 된다.
 *
 * <p>사슬 깊이에 상한을 둔다. 사람이 매번 한 줄씩 써야 하므로 실제로는 닿을 일이 거의 없고, 폭주를
 * 막는 안전선으로만 있다.
 *
 * <p><b>원본이 남긴 확인 대기 제안은 함께 거절한다.</b> 다시 물어본 것이니 옛 답은 버린다 — 그러지
 * 않으면 재시도가 낳은 제안과 옛 제안이 인박스에 함께 쌓여 같은 일정이 두 번 보인다.
 */
@RequiredArgsConstructor
public class RetryInterpretationJob {

    private final InterpretationJobRepository jobs;
    private final InterpretationJobQueue queue;
    private final ScheduleProposalRepository proposals;
    private final int maximumRetryDepth;
    private final Clock clock;

    public InterpretationJob retry(UUID userId, UUID jobId, String additionalText) {
        InterpretationJob original =
                jobs.findByIdAndUserId(jobId, userId).orElseThrow(() -> new InterpretationJobNotFoundException(jobId));
        boolean hasHint = additionalText != null && !additionalText.isBlank();
        if (!original.status().terminal()
                || original.retryDepth() >= maximumRetryDepth
                // 사슬을 이어가려면 새로 말해 준 것이 있어야 한다. 같은 입력을 그대로 다시 보내는 것은
                // 같은 답을 부른다.
                || (original.retriedFromJobId() != null && !hasHint)
                // 같은 잡을 두 번 재시도하지는 못한다. 깊이는 열고 폭은 막는다.
                || !jobs.findAlreadyRetried(userId, List.of(jobId)).isEmpty()) {
            throw new InterpretationJobNotRetryableException(jobId, original.status());
        }
        InterpretationJob retry = jobs.save(InterpretationJob.retryOf(
                original,
                UserCorrection.appendTo(original.inputText(), additionalText),
                original.inputObjectKeys(),
                clock.instant()));
        supersedePendingProposals(original);
        queue.enqueue(retry.id());
        return retry;
    }

    /**
     * 원본이 낳은 확인 대기 제안을 거절 처리한다. 이미 수락한 것은 건드리지 않는다 — 사용자가 이미
     * 일정으로 만든 것을 다시 물어본다고 없앨 수는 없다.
     */
    private void supersedePendingProposals(InterpretationJob original) {
        if (original.interpretationId() == null) {
            return;
        }
        proposals.findGroupMembers(original.userId(), List.of(original.interpretationId())).stream()
                .filter(proposal -> proposal.status() == ProposalStatus.PENDING)
                .forEach(proposal -> proposals.save(proposal.rejected()));
    }
}
