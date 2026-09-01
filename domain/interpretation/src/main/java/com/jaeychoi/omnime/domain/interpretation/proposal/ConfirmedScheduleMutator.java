package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

/**
 * 변경·취소 제안을 실제 일정에 반영한다. 돌려주는 값은 건드린 일정의 id다.
 *
 * <p>{@link ConfirmedScheduleCreator}와 짝이다 — 저쪽이 없던 일정을 만든다면 이쪽은 있던 일정을
 * 고치거나 지운다. 확정 일정은 {@code domain:schedule}의 것이고 {@code domain:interpretation}은 그
 * 모듈을 알지 못하므로, 엮는 일은 {@code app:api}가 한다.
 *
 * <p>부르는 쪽이 {@code proposal.targetScheduleId()}가 비어 있지 않음을 먼저 확인한다. 대상이 없는
 * 제안은 여기까지 오지 못한다.
 */
public interface ConfirmedScheduleMutator {

    /**
     * 초안이 말한 <b>바뀐 값</b>을 대상 일정에 얹는다.
     *
     * <p>제목은 바꾸지 않는다. 지시문이 변경·취소의 {@code title}을 "기존 일정을 가리키는 이름"으로
     * 쓰게 하므로, 그것을 새 제목으로 적으면 "주간 팀 회의"가 모델이 줄여 부른 "회의"로 덮인다.
     */
    UUID update(ScheduleProposal proposal);

    /** 대상 일정을 지운다. */
    UUID cancel(ScheduleProposal proposal);
}
