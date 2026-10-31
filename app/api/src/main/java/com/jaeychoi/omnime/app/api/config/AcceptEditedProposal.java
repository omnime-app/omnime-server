package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.interpretation.proposal.AcceptScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalAcceptResult;
import com.jaeychoi.omnime.domain.schedule.course.CourseRevision;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopDraft;
import com.jaeychoi.omnime.domain.schedule.course.ReviseCourse;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 제안 카드의 "고쳐서 추가"·"수정하기" — 만들기(수정) 화면에서 고친 값으로 일정을 만들고(고치고) 제안을 수락한다. 한 요청이다. 앱이 일정을 따로 만들고 제안을
 * 거절로 닫던 길은 기록에 "무시"로 남고, 둘 사이에서 실패하면 일정만 생기고 카드가 남았다.
 *
 * <p>만든 일정은 제안이 낳은 일정이다 — 출처가 AI 요청(메신저면 그 방)으로 이어진다. 코스가 있으면 일정과 한 트랜잭션이다.
 * {@code domain:interpretation}과 {@code domain:schedule}을 함께 아는 곳이 여기라 둔다.
 *
 * <p>하위 작업·코스 제안의 "수정하기"도 여기다(2026-10-31). 앱이 따로 저장하고 카드만 닫는 길이 아니라 <b>적기와 닫기가 한 요청</b>이다 —
 * 서버가 앱의 하위 작업 저장({@code PUT /v1/schedules/{id}/steps})·코스 입력과 같은 규칙(편집 권한·가린 칸·한도·기간·글자 수)으로 다시
 * 보고 직접 적으므로, "정말 저장했는지"를 따로 믿을 일이 없다. 적기가 실패하면 제안은 대기로 돌아간다.
 */
@RequiredArgsConstructor
public final class AcceptEditedProposal {

    private final AcceptScheduleProposal acceptScheduleProposal;
    private final CreateSchedule createSchedule;
    private final CreateItinerary createItinerary;
    /** 제안이 어디서 왔는지(메신저면 그 방). 운영에서는 {@link ProposalOriginLookup#of}다. */
    private final Function<ScheduleProposal, ScheduleOrigin> origins;
    /** 하위 작업·코스를 고치는 앞문 — 앱의 저장과 같다(편집 권한, 하위 작업을 가린 사람 막기, 마지막 수정·수정 기록). */
    private final EditSharedSchedule editSharedSchedule;

    private final ReplaceScheduleSteps replaceScheduleSteps;
    private final ReviseCourse reviseCourse;
    /** 코스의 더하기·바꾸기·빼기를 한 트랜잭션에 — 하나라도 실패하면 코스는 그대로다. */
    private final TransactionOperations transactions;

    public ScheduleProposalAcceptResult accept(
            UUID userId, UUID proposalId, NewSchedule input, List<CourseStopDraft> courseStops) {
        return acceptScheduleProposal.acceptEdited(userId, proposalId, proposal -> {
            ScheduleOrigin origin = origins.apply(proposal);
            return courseStops.isEmpty()
                    ? createSchedule
                            .createFromInterpretation(userId, input, proposal.id(), origin)
                            .id()
                    : createItinerary
                            .createFromEditedProposal(userId, input, proposal.id(), origin, courseStops)
                            .id();
        });
    }

    /** 변경 카드의 "수정하기" — {@code update}가 대상 일정 id를 받아 수정 화면의 값으로 고치고 고친 일정 id를 돌려준다. */
    public ScheduleProposalAcceptResult acceptChange(UUID userId, UUID proposalId, Function<UUID, UUID> update) {
        return acceptScheduleProposal.acceptEditedChange(userId, proposalId, update);
    }

    /**
     * 하위 작업 제안의 "수정하기" — 편집 화면이 저장한 목록({@code titles}, 화면의 차례)으로 대상 일정의 하위 작업을 통째로 바꾸고 제안을
     * 수락한다. 적는 길은 앱의 하위 작업 저장과 같다.
     */
    public ScheduleProposalAcceptResult acceptSteps(UUID userId, UUID proposalId, List<String> titles) {
        return acceptScheduleProposal.acceptEditedSteps(userId, proposalId, targetId -> {
            editSharedSchedule.editSteps(
                    userId, targetId, ownerId -> replaceScheduleSteps.replace(ownerId, targetId, titles));
            return targetId;
        });
    }

    /**
     * 코스 고치기 제안의 "수정하기" — 편집 화면이 저장한 더하기·바꾸기·빼기를 대상 여정에 한 번에 반영하고 제안을 수락한다. 규칙은 앱의 코스
     * 입력과 같다({@link ReviseCourse#reviseByPerson}).
     */
    public ScheduleProposalAcceptResult acceptCourse(UUID userId, UUID proposalId, CourseRevision revision) {
        return acceptScheduleProposal.acceptEditedCourse(userId, proposalId, targetId -> {
            transactions.executeWithoutResult(status -> editSharedSchedule.edit(
                    userId, targetId, ownerId -> reviseCourse.reviseByPerson(ownerId, targetId, revision)));
            return targetId;
        });
    }
}
