package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.TargetChange;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 제안이 기다리는 동안 대상의 시각이 바뀌었다. <b>새 앱이 수락 본문에 {@code checkStale: true}를 보낼 때만</b>
 * 나간다 — 옛 앱은 이 오류를 모르므로 지금처럼 반영된다. 제안은 PENDING 그대로이고, 앱은 사용자에게 묻고
 * {@code checkStale: false}로 다시 수락한다.
 */
public class ScheduleProposalTargetChangedException extends DomainException {

    private final List<TargetChange> changes;

    public ScheduleProposalTargetChangedException(UUID proposalId, List<TargetChange> changes) {
        super("Targets of schedule proposal " + proposalId + " changed since they were found: " + changes.size());
        this.changes = List.copyOf(changes);
    }

    public List<TargetChange> changes() {
        return changes;
    }
}
