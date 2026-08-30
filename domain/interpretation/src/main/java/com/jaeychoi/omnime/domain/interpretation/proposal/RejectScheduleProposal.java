package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class RejectScheduleProposal {

    private final ScheduleProposalRepository proposals;

    public void reject(UUID userId, UUID proposalId) {
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));
        proposals.save(proposal.rejected());
    }
}
