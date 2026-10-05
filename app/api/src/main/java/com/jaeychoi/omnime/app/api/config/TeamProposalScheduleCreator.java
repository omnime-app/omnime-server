package com.jaeychoi.omnime.app.api.config;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.TeamProposalApplier;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotesLimit;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.TeamScheduleAfterEndException;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 확인 없이 지나가는 모임 제안을 모임 일정으로 만든다(2026-10-05 연동 모임 서버 설계 8절). 만든 사람은 연동한 모임장(제안의
 * {@code userId}), 함께할 멤버는 모든 멤버이고, 참여 요청과 그 알림은 모임 일정 만들기 그대로다. 시간대는 연동한 사람의 것이다.
 *
 * <p>성격은 AI가 읽은 것으로 고른다(할 일→할 일, 기념일→기념일, 여정→여정, 챌린지→챌린지, 그 밖→일정). 모임 일정에는 개인 종류가
 * 없다. 하위 작업과 코스는 메모 줄로 보낸다 — 개인 일정이 종류를 고를 기회 없이 자동으로 들어갈 때와 같다.
 *
 * <p><b>만들 수 없으면 거짓</b>이다 — 모임이 끝나는 날 뒤에 시작하거나(409와 같은 사정) 그사이 모임이 진행 중이 아니게 됐을 때.
 * 해석이 제안을 "AI가 찾은 일정"에 남긴다.
 */
@Slf4j
@RequiredArgsConstructor
final class TeamProposalScheduleCreator implements TeamProposalApplier {

    /** 메모로 보낸 하위 작업 위에 다는 줄. 개인 일정의 자동 반영과 같다. */
    private static final String NOTE_HEADING = "—— 하위 작업";

    private final CreateTeamSchedule createTeamSchedule;
    private final GetUserProfile getUserProfile;
    private final ProposalOriginLookup origins;
    private final ScheduleNotesLimit notesLimit;

    @Override
    public boolean apply(ScheduleProposal accepted) {
        try {
            createTeamSchedule.createFromProposal(
                    accepted.userId(),
                    accepted.team().teamId(),
                    teamScheduleOf(accepted),
                    accepted.id(),
                    origins.of(accepted));
            return true;
        } catch (TeamScheduleAfterEndException | TeamUnavailableException cannotCreate) {
            log.info("team proposal {} kept for review: {}", accepted.id(), cannotCreate.toString());
            return false;
        }
    }

    private NewTeamSchedule teamScheduleOf(ScheduleProposal proposal) {
        List<String> steps = proposal.proposedSteps();
        ScheduleDraft draft = steps.isEmpty()
                ? proposal.proposedSchedule()
                : proposal.proposedSchedule().withNoteLines(NOTE_HEADING, steps);
        DraftCourse course = draft.course();
        String description = course.isEmpty()
                ? draft.description()
                : ProposalScheduleCreator.withCourseLines(
                        draft.description(), course, notesLimit.maxNotesFor(proposal.userId()));
        ZoneId timezone = getUserProfile.byId(proposal.userId()).user().timezone();
        // 종료 시각을 찾지 못했으면 길이 0인 일정으로 만든다. 없는 사실을 지어내지 않는다.
        OffsetDateTime endAt = draft.endAt() != null ? draft.endAt() : draft.startAt();
        return new NewTeamSchedule(
                new NewSchedule(
                        draft.title(),
                        description,
                        draft.startAt(),
                        endAt,
                        draft.isAllDay(),
                        timezone.getId(),
                        draft.location(),
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.valueOf(draft.recurrence().name()),
                        draft.recurrenceEndAt(),
                        null,
                        draft.recurrenceWeekdays(),
                        draft.anniversarySinceYear(),
                        List.of()),
                typeOf(draft.kind()),
                TeamAudience.ALL,
                List.of(),
                null);
    }

    /** 두 도메인이 같은 다섯 성격을 각자 든다. 하나씩 적어 한쪽에 값이 늘면 컴파일에서 걸리게 한다. */
    static TeamCategoryType typeOf(DraftCategoryKind kind) {
        if (kind == null) {
            return TeamCategoryType.PLAIN;
        }
        return switch (kind) {
            case PLAIN -> TeamCategoryType.PLAIN;
            case TODO -> TeamCategoryType.TODO;
            case CHALLENGE -> TeamCategoryType.CHALLENGE;
            case ANNIVERSARY -> TeamCategoryType.ANNIVERSARY;
            case ITINERARY -> TeamCategoryType.ITINERARY;
        };
    }
}
