package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 제안을 수락해 확정 일정을 만든다. 만들어진 일정의 id를 돌려준다. */
@RequiredArgsConstructor
public class AcceptScheduleProposal {

    private final ScheduleProposalRepository proposals;
    private final ScheduleCategoryChecker categories;
    private final ConfirmedScheduleCreator schedules;

    /**
     * {@code categoryId}는 사용자가 이 화면에서 고른 카테고리이고, 고르지 않았으면 {@code null}이다.
     * 무카테고리 일정은 정상이므로 {@code null}은 그대로 통과한다.
     */
    public UUID accept(UUID userId, UUID proposalId, UUID categoryId) {
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));

        // 카테고리 확인을 상태 변경보다 먼저 한다. 뒤로 미루면 잘못된 카테고리 하나에 제안이 일정
        // 없이 ACCEPTED로 굳어 다시 수락할 수도 없다. 여기서 막히면 제안은 PENDING 그대로라
        // 사용자가 카테고리만 고쳐 다시 수락할 수 있다.
        if (categoryId != null) {
            categories.requireOwned(userId, categoryId);
        }

        // 상태를 먼저 뒤집어 이미 처리된 제안을 걸러낸 뒤에 일정을 만든다. 순서를 바꾸면 중복 수락이
        // 일정 두 개를 남긴다.
        proposals.save(proposal.accepted());
        return schedules.createFrom(proposal, categoryId);
    }
}
