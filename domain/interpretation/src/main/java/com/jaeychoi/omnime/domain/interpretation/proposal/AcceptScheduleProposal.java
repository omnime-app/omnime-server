package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 제안을 수락해 확정 일정을 만든다. 만들어진 일정의 id를 돌려준다. */
@RequiredArgsConstructor
public class AcceptScheduleProposal {

    private final ScheduleProposalRepository proposals;
    private final ScheduleCategoryChecker categories;
    private final ConfirmedScheduleCreator schedules;
    private final ConfirmedScheduleMutator mutations;

    /**
     * {@code choices}는 사용자가 이 화면에서 고른 카테고리와 미리 알림이다. 아무것도 고르지 않은
     * 수락도 정상이므로 빈 선택은 그대로 통과한다.
     *
     * <p><b>선택은 생성에만 쓴다.</b> 변경·취소의 대상 일정에는 이미 카테고리와 알림이 붙어 있고,
     * 그것은 사용자가 그 일정을 만들 때 고른 것이다. 메시지 한 줄을 읽고 덮어쓸 이유가 없다.
     */
    public UUID accept(UUID userId, UUID proposalId, ScheduleAcceptChoices choices) {
        ScheduleAcceptChoices chosen = choices == null ? ScheduleAcceptChoices.none() : choices;
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));

        // 변경·취소는 가리키는 일정이 있어야 반영할 수 있다. 막지 않으면 확정 경로가 생성 하나뿐이라
        // "4시로 변경"이 4시 회의를 새로 만들고 3시 회의를 그대로 남긴다. 제안은 PENDING으로 남으므로
        // 사용자가 대상을 고른 뒤에 다시 수락할 수 있다.
        if (proposal.type() != ProposalType.CREATE && proposal.targetScheduleId() == null) {
            throw new ScheduleProposalTargetUnknownException(proposalId);
        }

        // 카테고리 확인을 상태 변경보다 먼저 한다. 뒤로 미루면 잘못된 카테고리 하나에 제안이 일정
        // 없이 ACCEPTED로 굳어 다시 수락할 수도 없다. 여기서 막히면 제안은 PENDING 그대로라
        // 사용자가 카테고리만 고쳐 다시 수락할 수 있다.
        if (chosen.categoryId() != null) {
            categories.requireOwned(userId, chosen.categoryId());
        }

        // 상태를 먼저 뒤집어 이미 처리된 제안을 걸러낸 뒤에 일정을 만든다. 순서를 바꾸면 중복 수락이
        // 일정 두 개를 남긴다.
        proposals.save(proposal.accepted());
        return switch (proposal.type()) {
            case CREATE -> schedules.createFrom(proposal, chosen);
            case UPDATE -> mutations.update(proposal);
            case CANCEL -> mutations.cancel(proposal);
        };
    }
}
