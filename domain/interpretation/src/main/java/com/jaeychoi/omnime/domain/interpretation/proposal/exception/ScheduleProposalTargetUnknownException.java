package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 변경·취소 제안인데 어느 일정을 가리키는지 알 수 없어 반영할 수 없다.
 *
 * <p>이 제안을 그냥 수락하면 <b>새 일정이 하나 만들어진다</b> — 확정 경로가 생성 하나뿐이라서다.
 * "회의가 4시로 변경"이 4시 회의를 새로 만들고 3시 회의를 남기는 것이 정확히 그 모양이고, 취소는
 * 취소된 일정이 하나 더 생긴다. 대상을 모르면 아무것도 하지 않는 편이 낫다.
 */
public class ScheduleProposalTargetUnknownException extends DomainException {

    public ScheduleProposalTargetUnknownException(UUID id) {
        super("Schedule proposal " + id + " does not point at a schedule to change");
    }
}
