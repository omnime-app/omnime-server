package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** AI Inbox 목록. 상태별로 최신순 전부를 돌려준다. */
@RequiredArgsConstructor
public class ListScheduleProposals {

    private final ScheduleProposalRepository proposals;

    public List<ScheduleProposal> list(UUID userId, ProposalStatus status) {
        return proposals.findByUserIdAndStatus(userId, status);
    }
}
