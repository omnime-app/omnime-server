package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 저장된 AI 제안 한 건. AI Inbox가 보는 단위다.
 *
 * <p>{@code confidence}는 초안이 아니라 해석 전체를 설명하므로 이 레벨에 둔다. {@code originalMessage}는
 * 사용자가 판단할 때 원문을 되짚어 볼 수 있게 남긴다.
 *
 * <p>{@code promptVersion}은 이 제안을 만들어 낸 지시문의 이름이다. 지시문을 고치면 같은 입력에서
 * 다른 결과가 나오므로, 나중에 잘못 읽힌 제안을 볼 때 어느 지시문이 만든 것인지 알 수 있어야 한다.
 * 지시문이 생기기 전에 저장된 제안에는 없으므로 {@code null}일 수 있다.
 *
 * <p>제목과 시작 시각이 없는 것은 일정이 아니다. 그런 해석 결과는 제안으로 만들어질 수 없다 —
 * 생성자가 막으므로 인박스에도 응답에도 나타나지 않는다.
 */
public record ScheduleProposal(
        UUID id,
        UUID userId,
        ProposalType type,
        ProposalStatus status,
        double confidence,
        String promptVersion,
        String originalMessage,
        ScheduleDraft proposedSchedule) {

    public ScheduleProposal {
        if (proposedSchedule == null
                || proposedSchedule.title() == null
                || proposedSchedule.title().isBlank()
                || proposedSchedule.startAt() == null) {
            throw new NoScheduleFoundException();
        }
    }

    public static ScheduleProposal pending(
            UUID userId,
            ProposalType type,
            double confidence,
            String promptVersion,
            String originalMessage,
            ScheduleDraft draft) {
        return new ScheduleProposal(
                UuidV7.generate(),
                userId,
                type,
                ProposalStatus.PENDING,
                confidence,
                promptVersion,
                originalMessage,
                draft);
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
                id, userId, type, resolution, confidence, promptVersion, originalMessage, proposedSchedule);
    }
}
