package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 제안을 수락해 확정 일정을 만든다. 만들어진 일정의 id를 돌려준다. */
@RequiredArgsConstructor
public class AcceptScheduleProposal {

    private final ScheduleProposalRepository proposals;
    private final ConfirmedScheduleCreator schedules;

    public UUID accept(UUID userId, UUID proposalId) {
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));

        // 상태를 먼저 뒤집어 이미 처리된 제안을 걸러낸 뒤에 일정을 만든다. 순서를 바꾸면 중복 수락이
        // 일정 두 개를 남긴다.
        proposals.save(proposal.accepted());
        return schedules.createFrom(proposal);
    }
}
