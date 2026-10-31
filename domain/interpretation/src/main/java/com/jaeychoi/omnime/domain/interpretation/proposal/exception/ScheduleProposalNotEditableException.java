package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 고쳐서 받아들일 수 없는 제안이다. "고쳐서 추가"는 새 일정 제안만, "수정하기"(고쳐서 반영)는 대상이 하나로 정해진 변경·하위 작업·코스
 * 제안만 그 종류에 맞는 길로 받는다. 취소·참여 답과 대상이 여럿이거나 아직 없는 제안은 고칠 화면이 없다.
 */
public class ScheduleProposalNotEditableException extends DomainException {

    public ScheduleProposalNotEditableException(UUID proposalId) {
        super("Schedule proposal " + proposalId + " cannot be accepted with edits");
    }
}
