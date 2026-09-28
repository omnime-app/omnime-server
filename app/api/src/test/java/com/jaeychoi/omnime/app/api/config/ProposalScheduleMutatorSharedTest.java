package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.interpretation.proposal.AcceptScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleAcceptChoices;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ReviseCourse;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * 함께 편집하는 사람이 AI 제안(분석)을 수락할 때. 남의 일정도 <b>편집 자리면</b> 고친다 — 앱의 수정과 같은 길로, 마지막 수정을
 * 남기고. 자리는 <b>수락하는 순간</b> 다시 본다: 보기만으로 바뀌었으면 403, 빠졌으면 없는 일정이다. 취소는 소유자만이다.
 */
class ProposalScheduleMutatorSharedTest {

    private static final Instant NOW = Instant.parse("2026-09-28T01:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleStepChecks checks = new InMemoryScheduleStepChecks();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final UpdateSchedule updateSchedule =
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll());
    private final ReplaceScheduleSteps replace =
            new ReplaceScheduleSteps(schedules, steps, checks, userId -> 10, 40, CLOCK);
    private final ProposalScheduleMutator mutator = new ProposalScheduleMutator(
            new GetSchedule(schedules),
            updateSchedule,
            new DeleteSchedule(schedules),
            new ListScheduleSteps(steps, checks),
            replace,
            overrides,
            new ReviseOccurrence(overrides),
            new CancelOccurrence(overrides),
            userId -> ZoneId.of("Asia/Seoul"),
            CLOCK,
            access,
            new UpdateSharedSchedule(access, schedules, updateSchedule, members, CLOCK),
            new EditSharedSchedule(access, members, CLOCK),
            new ProposalCourseEditor(
                    access,
                    new ProposalItineraryCourses(
                            schedules, members, ItineraryCategories.NONE, new InMemoryCourseStops()),
                    new ReviseCourse(
                            schedules,
                            ItineraryCategories.NONE,
                            new InMemoryCourseStops(),
                            new CourseStopLimits(100, 40, 100, 200),
                            CLOCK),
                    new EditSharedSchedule(access, members, CLOCK),
                    new CourseStopLimits(100, 40, 100, 200),
                    TransactionOperations.withoutTransaction()));

    private final Schedule meeting = schedules.save(Schedule.create(OWNER, meeting()));

    {
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);
    }

    @Test
    void letsAnEditorApplyAChangeToTheOwnersSchedule() {
        mutator.update(renaming(EDITOR, "A사 미팅"), meeting.id());

        assertThat(schedules
                        .findByIdAndUserId(meeting.id(), OWNER)
                        .orElseThrow()
                        .title())
                .isEqualTo("A사 미팅");
        assertThat(members.lastEditOf(meeting.id()).orElseThrow().userId())
                .as("앱의 수정과 같이 마지막 수정을 남긴다")
                .isEqualTo(EDITOR);
    }

    @Test
    void letsAnEditorAddSteps() {
        mutator.addSteps(adding(EDITOR, List.of("견적 보내기", "자료 준비")), meeting.id());

        assertThat(new ListScheduleSteps(steps, checks).forSchedule(meeting.id()))
                .extracting(ScheduleStep::title)
                .containsExactly("견적 보내기", "자료 준비");
        assertThat(members.lastEditOf(meeting.id()).orElseThrow().userId()).isEqualTo(EDITOR);
    }

    /** 제안을 받은 뒤 보기만으로 바뀌었다. 수락하는 순간 다시 보므로 고치지 못한다. */
    @Test
    void refusesOnceTheEditorWasTurnedIntoAViewer() {
        members.changeRole(meeting.id(), EDITOR, ScheduleRole.VIEWER);

        assertThatThrownBy(() -> mutator.update(renaming(EDITOR, "A사 미팅"), meeting.id()))
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.VIEW_ONLY));
        assertThatThrownBy(() -> mutator.addSteps(adding(EDITOR, List.of("견적")), meeting.id()))
                .isInstanceOf(SchedulePermissionDeniedException.class);
        assertThat(schedules
                        .findByIdAndUserId(meeting.id(), OWNER)
                        .orElseThrow()
                        .title())
                .isEqualTo("고객사 미팅");
    }

    /** 함께하기에서 빠졌으면 그 일정은 없는 것이다 — 있는지 알려 주지 않는다. */
    @Test
    void treatsAScheduleTheEditorLeftAsGone() {
        members.remove(meeting.id(), EDITOR);

        assertThatThrownBy(() -> mutator.update(renaming(EDITOR, "A사 미팅"), meeting.id()))
                .isInstanceOf(ScheduleTargetGoneException.class);
    }

    /** 앱에서도 함께하는 사람의 삭제는 나가기다. AI 제안으로 남의 일정을 모두의 달력에서 지우지 않는다. */
    @Test
    void keepsCancellingToTheOwner() {
        assertThatThrownBy(() -> mutator.cancel(cancelling(EDITOR), meeting.id()))
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.OWNER_ONLY));
        assertThat(schedules.findByIdAndUserId(meeting.id(), OWNER)).isPresent();
    }

    /** 소유자는 지금 그대로다. */
    @Test
    void leavesTheOwnersPathAsItWas() {
        mutator.update(renaming(OWNER, "A사 미팅"), meeting.id());
        mutator.cancel(cancelling(OWNER), meeting.id());

        assertThat(schedules.findByIdAndUserId(meeting.id(), OWNER)).isEmpty();
    }

    /** 수락 전체 흐름 — 대상이 하나뿐이라 자리를 잃은 거절이 그대로 403으로 나가고, 제안은 대기로 돌아간다. */
    @Test
    void acceptingAsADemotedEditorFailsAndLeavesTheProposalPending() {
        InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
        AcceptScheduleProposal accept = accepting(proposals);
        ScheduleProposal pending =
                proposals.save(pending(EDITOR, ProposalType.UPDATE, draftRenaming("A사 미팅"), List.of()));

        accept.accept(EDITOR, pending.id(), ScheduleAcceptChoices.none());
        assertThat(schedules
                        .findByIdAndUserId(meeting.id(), OWNER)
                        .orElseThrow()
                        .title())
                .isEqualTo("A사 미팅");

        ScheduleProposal second =
                proposals.save(pending(EDITOR, ProposalType.UPDATE, draftRenaming("B사 미팅"), List.of()));
        members.changeRole(meeting.id(), EDITOR, ScheduleRole.VIEWER);
        assertThatThrownBy(() -> accept.accept(EDITOR, second.id(), ScheduleAcceptChoices.none()))
                .isInstanceOf(SchedulePermissionDeniedException.class);
        assertThat(proposals
                        .findByIdAndUserId(second.id(), EDITOR)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.PENDING);
    }

    private AcceptScheduleProposal accepting(InMemoryScheduleProposals proposals) {
        return new AcceptScheduleProposal(
                proposals,
                (userId, categoryId) -> {},
                (proposal, choices) -> UUID.randomUUID(),
                mutator,
                new InMemoryScheduleStepsLookup(),
                (userId, scheduleIds) -> Map.of(),
                new com.jaeychoi.omnime.domain.interpretation.proposal.TargetTimesLookup() {
                    @Override
                    public Map<UUID, com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot> timesOf(
                            UUID userId, java.util.Collection<UUID> scheduleIds) {
                        return Map.of();
                    }
                },
                new InMemoryCancelledScheduleArchive(),
                new UndoWindow(Duration.ofDays(7), CLOCK));
    }

    private ScheduleProposal renaming(UUID userId, String newTitle) {
        return pending(userId, ProposalType.UPDATE, draftRenaming(newTitle), List.of())
                .accepted();
    }

    private ScheduleProposal adding(UUID userId, List<String> additions) {
        return pending(userId, ProposalType.ADD_STEPS, ScheduleDraft.empty(), additions)
                .accepted();
    }

    private ScheduleProposal cancelling(UUID userId) {
        return pending(userId, ProposalType.CANCEL, ScheduleDraft.empty(), List.of())
                .accepted();
    }

    private ScheduleProposal pending(UUID userId, ProposalType type, ScheduleDraft draft, List<String> additions) {
        return ScheduleProposal.pending(
                userId,
                null,
                type,
                List.of(meeting.id()),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "메모",
                List.of(),
                draft,
                InterpretationTrace.unknown(),
                additions,
                StepEdits.none(),
                null,
                0);
    }

    private static ScheduleDraft draftRenaming(String newTitle) {
        return new ScheduleDraft(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                DraftCategoryKind.PLAIN,
                DraftRecurrence.NONE,
                null,
                null,
                null,
                null,
                newTitle,
                null);
    }

    private static NewSchedule meeting() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-24T15:00:00+09:00");
        return new NewSchedule(
                "고객사 미팅", null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }
}
