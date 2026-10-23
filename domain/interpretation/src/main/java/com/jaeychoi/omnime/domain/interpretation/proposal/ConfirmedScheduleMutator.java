package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.exception.CourseEditsNothingToApplyException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.OccurrenceTargetException;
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
     * {@link #update(ScheduleProposal, UUID)}와 같되 반복 대상이면 {@code occurrence}가 이번 회차만인지 정한다. 이번 회차만이면
     * 그 회차만 옮기거나 이름·장소를 바꾼다(기준은 그 회차의 지금 시각). 회차를 모르면·그 회차가 없으면·종류만 바꾸는
     * 변경이면 {@link OccurrenceTargetException}이다. 반복이 아닌 대상은 그 일정 자체에 반영한다.
     *
     * <p>기본 구현은 회차를 보지 않고 계열에 반영한다(대역).
     */
    default UUID update(ScheduleProposal proposal, UUID targetId, Occurrence occurrence) {
        return update(proposal, targetId);
    }

    /**
     * {@link #cancel(ScheduleProposal, UUID)}와 같되 이번 회차만이면 그 회차만 지운다. 이미 지운 회차면 성공으로 친다 —
     * 바라던 상태다. 기본 구현은 계열을 지운다(대역).
     */
    default UUID cancel(ScheduleProposal proposal, UUID targetId, Occurrence occurrence) {
        return cancel(proposal, targetId);
    }

    /**
     * 찾을 때 회차를 고정하지 못했고 앱도 날짜를 보내지 않은 반복 대상(사용자가 검색에서 고른 일정 등)에 "이번 회차만"이
     * 가리킬 회차의 원래 날짜 — 제안에 남은 조건의 기간 안 첫 회차, 기간이 없거나 그 안에 없으면 지금 이후 다음 회차(회차 예외
     * 반영). 반복이 아니거나 가리킬 회차가 없으면 빈 값이다. 기본 구현은 모른다(대역).
     */
    default Optional<LocalDate> occurrenceFor(ScheduleProposal proposal, UUID targetId) {
        return Optional.empty();
    }

    /**
     * 반복 대상의 어느 회차에 반영할지.
     *
     * @param thisOnly 이번 회차만인가. 거짓이면 계열 전체다
     * @param date 그 회차의 원래 날짜. 찾을 때 고정했거나 앱이 보낸 것이다. 모르면 비어 있다
     */
    record Occurrence(boolean thisOnly, LocalDate date) {

        private static final Occurrence SERIES = new Occurrence(false, null);

        public static Occurrence series() {
            return SERIES;
        }
    }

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

    /**
     * 여정의 코스를 고친다 — 더하기·바꾸기·빼기를 <b>한 트랜잭션에</b>. 곳은 <b>반영하는 순간의 코스에서</b> 다시 찾는다(맞춰 둔 줄은
     * id로, 대상을 고르기 전에 온 줄은 이름으로). 그사이 지워진 곳은 건너뛰고, 반영할 것이 하나도 없으면
     * {@link CourseEditsNothingToApplyException}. 한 줄이라도 쓰지 못하면(한도 초과 등) 아무것도 쓰지 않는다. 여정 기간 밖의 날도
     * 받는다.
     *
     * <p>기본 구현은 없다(대역) — 코스를 모르는 대역에는 코스 고치기 제안이 오지 않는다.
     */
    default UUID editCourse(ScheduleProposal proposal, UUID targetId) {
        throw new UnsupportedOperationException("course edits are not supported here");
    }

    /**
     * 그 모임 일정 참여 요청에 제안의 답({@code inviteAnswer}, JOIN·DECLINE)으로 답한다 — 모임 화면의 참여·불참과 같은 길이다(불참은 만든
     * 사람에게 알림, 이미 같은 답이면 그대로). 답할 수 없는 요청이면(이미 지난 일정·나간 모임) 그 길의 예외가 그대로 올라간다.
     *
     * <p>기본 구현은 없다(대역) — 참여 답을 모르는 대역에는 참여 답 제안이 오지 않는다.
     */
    default UUID answerInvite(ScheduleProposal proposal, UUID targetId) {
        throw new UnsupportedOperationException("invite answers are not supported here");
    }
}
