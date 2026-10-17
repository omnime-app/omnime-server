package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import com.jaeychoi.omnime.domain.interpretation.proposal.AcceptScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalAcceptResult;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopDraft;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 제안 카드의 "고쳐서 추가"·"수정하기" — 만들기(수정) 화면에서 고친 값으로 일정을 만들고(고치고) 제안을 수락한다. 한 요청이다. 앱이 일정을 따로 만들고 제안을
 * 거절로 닫던 길은 기록에 "무시"로 남고, 둘 사이에서 실패하면 일정만 생기고 카드가 남았다.
 *
 * <p>만든 일정은 제안이 낳은 일정이다 — 출처가 AI 요청(메신저면 그 방)으로 이어진다. 코스가 있으면 일정과 한 트랜잭션이다.
 * {@code domain:interpretation}과 {@code domain:schedule}을 함께 아는 곳이 여기라 둔다.
 */
@RequiredArgsConstructor
public final class AcceptEditedProposal {

    private final AcceptScheduleProposal acceptScheduleProposal;
    private final CreateSchedule createSchedule;
    private final CreateItinerary createItinerary;
    /** 제안이 어디서 왔는지(메신저면 그 방). 운영에서는 {@link ProposalOriginLookup#of}다. */
    private final Function<ScheduleProposal, ScheduleOrigin> origins;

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
}
