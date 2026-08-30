package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 저장된 AI 제안 한 건. AI Inbox가 보는 단위다.
 *
 * <p>{@code groupId}는 같은 입력에서 함께 나온 제안들을 묶는다. 시간표 사진 한 장이 제안 다섯 건이
 * 되면 사용자는 그것을 한 덩어리로 본다. 한 건뿐이면 묶을 것이 없어 비어 있고, 이 값이 생기기 전에
 * 쌓인 행도 마찬가지라 두 경우가 자연스럽게 같은 모양이다.
 *
 * <p>{@code truncated}는 입력에 상한보다 많은 일정이 있었다는 뜻이다. 묶음 전체의 성질이라 묶음의 모든
 * 행이 같은 값을 든다 — 초과분이 아무 신호 없이 사라지면 한 건만 뽑던 시절의 버그를 상한만 옮겨
 * 되풀이하는 것이다.
 *
 * <p>{@code confidence}는 초안이 아니라 이 제안 하나에 대한 해석의 확신이라 이 레벨에 둔다. 한 입력에서
 * 제안이 여럿 나오면 값도 제각각이다 — 둘은 확실하고 셋은 흐릿할 수 있다. {@code originalMessage}는
 * 사용자가 판단할 때 원문을 되짚어 볼 수 있게 남긴다.
 *
 * <p>{@code trace}는 이 제안을 만들어 낸 지시문·모델·모델의 답이다. 같은 입력이라도 지시문이나
 * 모델이 바뀌면 다르게 읽히므로, 잘못 읽힌 제안을 나중에 볼 때 무엇이 만든 것인지 알 수 있어야 한다.
 *
 * <p>제목과 시작 시각이 없는 것은 일정이 아니다. 그런 해석 결과는 제안으로 만들어질 수 없다 —
 * 생성자가 막으므로 인박스에도 응답에도 나타나지 않는다.
 */
public record ScheduleProposal(
        UUID id,
        UUID userId,
        UUID groupId,
        ProposalType type,
        ProposalStatus status,
        double confidence,
        boolean truncated,
        String originalMessage,
        ScheduleDraft proposedSchedule,
        InterpretationTrace trace) {

    public ScheduleProposal {
        if (proposedSchedule == null || !proposedSchedule.describesSchedule()) {
            throw new NoScheduleFoundException();
        }
        trace = trace == null ? InterpretationTrace.unknown() : trace;
    }

    public static ScheduleProposal pending(
            UUID userId,
            UUID groupId,
            ProposalType type,
            double confidence,
            boolean truncated,
            String originalMessage,
            ScheduleDraft draft,
            InterpretationTrace trace) {
        return new ScheduleProposal(
                UuidV7.generate(),
                userId,
                groupId,
                type,
                ProposalStatus.PENDING,
                confidence,
                truncated,
                originalMessage,
                draft,
                trace);
    }

    public ScheduleProposal accepted() {
        return resolvedAs(ProposalStatus.ACCEPTED);
    }

    public ScheduleProposal rejected() {
        return resolvedAs(ProposalStatus.REJECTED);
    }

    private ScheduleProposal resolvedAs(ProposalStatus resolution) {
        if (status != ProposalStatus.PENDING) {
            throw new ScheduleProposalAlreadyResolvedException(id, status);
        }
        return new ScheduleProposal(
                id, userId, groupId, type, resolution, confidence, truncated, originalMessage, proposedSchedule, trace);
    }
}
