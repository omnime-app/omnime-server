package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.StepEditsNothingToApplyException;

/**
 * 변경·취소 제안을 실제 일정에 반영한다. 돌려주는 값은 건드린 일정의 id다.
 *
 * <p>{@link ConfirmedScheduleCreator}와 짝이다 — 저쪽이 없던 일정을 만든다면 이쪽은 있던 일정을
 * 고치거나 지운다. 확정 일정은 {@code domain:schedule}의 것이고 {@code domain:interpretation}은 그
 * 모듈을 알지 못하므로, 엮는 일은 {@code app:api}가 한다.
 *
 * <p><b>대상을 인자로 받는다.</b> 한 제안이 대상을 여럿 가리킬 수 있어서 제안에서 하나를 꺼내 쓸 수
 * 없고, 부르는 쪽이 대상마다 한 번씩 부른다.
 *
 * <p>대상이 이미 사라졌으면 {@link ScheduleTargetGoneException}을 던진다. 부르는 쪽은 그것으로 이 대상
 * 하나만 건너뛸지 판단한다.
 */
public interface ConfirmedScheduleMutator {

    /**
     * 초안이 말한 <b>바뀐 값</b>을 {@code targetId}가 가리키는 일정에 얹는다.
     *
     * <p>초안의 {@code title}은 새 제목으로 쓰지 않는다. 지시문이 변경·취소의 {@code title}을 "기존 일정을 가리키는
     * 이름"으로 쓰게 하므로, 그것을 새 제목으로 적으면 "주간 팀 회의"가 모델이 줄여 부른 "회의"로 덮인다. 새 제목은 따로
     * 온 {@code newTitle}이다. 종일 일정에 분 단위 이동이 오면 {@code AllDayTimeShiftException}으로 거절한다.
     */
    UUID update(ScheduleProposal proposal, UUID targetId);

    /** {@code targetId}가 가리키는 일정을 지운다. */
    UUID cancel(ScheduleProposal proposal, UUID targetId);

    /**
     * 제안이 든 하위 작업을 {@code targetId}가 가리키는 일정에 채운다. <b>일정 자체는 바뀌지 않는다.</b>
     *
     * <p>이미 적어 둔 하위 작업이 있으면 <b>덮지 않고 뒤에 붙인다.</b> 두 줄 적어 둔 사람이 눌렀을 때
     * 그것이 사라지면 다시는 누르지 않는다 — 사용자가 손으로 적은 것은 AI가 지은 것보다 굳다.
     */
    UUID addSteps(ScheduleProposal proposal, UUID targetId);

    /**
     * 하위 작업을 고친다 — 이름 바꾸기·지우기·체크·체크 풀기, 그리고 함께 온 더하기. 줄은 <b>반영하는 순간의
     * 목록에서</b> 제목으로 다시 찾는다. 하나도 못 찾으면 {@link StepEditsNothingToApplyException}.
     */
    UUID editSteps(ScheduleProposal proposal, UUID targetId);
}
