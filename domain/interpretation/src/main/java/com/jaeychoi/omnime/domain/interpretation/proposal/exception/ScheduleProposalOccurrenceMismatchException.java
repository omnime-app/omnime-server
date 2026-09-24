package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 서버가 찾을 때 고정한 회차와 다른 날짜가 수락 본문에 왔다. 앱이 오래된 카드를 보고 있다는 뜻이라 반영하지 않고, 제안은
 * 대기 그대로다 — 앱은 제안을 다시 읽어 고정한 날짜를 보여 준다.
 */
public class ScheduleProposalOccurrenceMismatchException extends DomainException {

    public ScheduleProposalOccurrenceMismatchException(
            UUID proposalId, UUID scheduleId, LocalDate pinned, LocalDate sent) {
        super("Proposal " + proposalId + " pinned occurrence " + pinned + " of schedule " + scheduleId
                + " but the request named " + sent);
    }
}
