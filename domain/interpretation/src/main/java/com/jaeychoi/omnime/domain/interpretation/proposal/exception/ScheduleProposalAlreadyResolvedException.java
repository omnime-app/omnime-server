package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.support.common.DomainException;

/** 이미 수락하거나 거절한 제안을 다시 처리하려 한 경우다. 인박스가 두 기기에서 열려 있으면 생긴다. */
public class ScheduleProposalAlreadyResolvedException extends DomainException {

    public ScheduleProposalAlreadyResolvedException(UUID id, ProposalStatus status) {
        super("Schedule proposal " + id + " is already " + status);
    }

    /**
     * 경합에서 진 경우다. <b>상태를 적지 않는다</b> — 이긴 요청이 무엇으로 뒤집었는지는 여기서 알
     * 수 없고, 다시 읽어 확인하자고 한 행을 더 쓰면 그 값도 다음 순간에는 옛것이다. 사용자에게
     * 필요한 것은 "이 결정은 이미 났다"이고 그 뒤는 목록을 다시 읽으면 보인다.
     */
    public ScheduleProposalAlreadyResolvedException(UUID id) {
        super("Schedule proposal " + id + " was resolved by another request");
    }
}
