package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ReviseCourse;
import com.jaeychoi.omnime.domain.schedule.history.InMemoryScheduleEditHistory;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditChange;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditEntry;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditField;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * AI 제안을 수락해 바뀐 것도 수정 기록이다(기획 2026-10-09). 함께 보는 일정이면 <b>소유자가</b> 수락한 것도 남고, 함께 편집하는 사람의 수락은 앱의
 * 수정 길이 한 줄만 남긴다. 혼자 쓰는 일정은 남기지 않는다.
 */
class ProposalEditHistoryTest {

    private static final Instant NOW = Instant.parse("2026-10-09T01:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleStepChecks checks = new InMemoryScheduleStepChecks();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryCourseStops courseStops = new InMemoryCourseStops();
    private final InMemoryScheduleEditHistory history = new InMemoryScheduleEditHistory();
    private final RecordScheduleEdit edits = new RecordScheduleEdit(
            history, schedules, steps, courseStops, members, new InMemoryTeamScheduleRecords(), CLOCK);
    private final UpdateSchedule updateSchedule =
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll());
    private final ReplaceScheduleSteps replace =
            new ReplaceScheduleSteps(schedules, steps, checks, userId -> 10, 40, CLOCK);
    private final EditSharedSchedule sharedEdits = new EditSharedSchedule(
            access, members, CLOCK, new InMemoryTeamScheduleRecords(), TeamScheduleChanges.none(), edits);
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
            new UpdateSharedSchedule(
                    access, schedules, updateSchedule, members, CLOCK, TeamScheduleChanges.none(), edits),
            sharedEdits,
            new ProposalCourseEditor(
                    access,
                    new ProposalItineraryCourses(schedules, members, ItineraryCategories.NONE, courseStops),
                    new ReviseCourse(
                            schedules,
                            ItineraryCategories.NONE,
                            courseStops,
                            new CourseStopLimits(100, 40, 100, 200),
                            CLOCK),
                    sharedEdits,
                    new CourseStopLimits(100, 40, 100, 200),
                    TransactionOperations.withoutTransaction(),
                    edits),
            TeamScheduleChanges.none(),
            edits);

    private final Schedule meeting = schedules.save(Schedule.create(OWNER, meeting()));

    @Test
    void recordsAChangeTheOwnerAcceptedOnASharedSchedule() {
        members.join(meeting.id(), EDITOR, ScheduleRole.VIEWER);

        mutator.update(renaming(OWNER, "A사 미팅"), meeting.id());

        assertThat(history.of(meeting.id())).singleElement().satisfies(entry -> {
            assertThat(entry.editorId()).isEqualTo(OWNER);
            assertThat(entry.changes()).extracting(ScheduleEditChange::field).containsExactly(ScheduleEditField.TITLE);
        });
    }

    @Test
    void recordsStepsTheOwnerAcceptedOnASharedSchedule() {
        members.join(meeting.id(), EDITOR, ScheduleRole.VIEWER);

        mutator.addSteps(adding(OWNER, List.of("견적 보내기")), meeting.id());

        assertThat(history.of(meeting.id()).get(0).changes().get(0).after().stepTitles())
                .containsExactly("견적 보내기");
    }

    /** 함께 편집하는 사람의 수락은 앱의 수정 길을 지난다 — 그 길이 한 줄을 남긴다(두 줄이 아니다). */
    @Test
    void recordsAnEditorsAcceptedChangeOnce() {
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);

        mutator.update(renaming(EDITOR, "A사 미팅"), meeting.id());

        assertThat(history.of(meeting.id()))
                .extracting(ScheduleEditEntry::editorId)
                .containsExactly(EDITOR);
    }

    @Test
    void recordsNothingOnAScheduleNobodyElseSees() {
        mutator.update(renaming(OWNER, "A사 미팅"), meeting.id());

        assertThat(history.of(meeting.id())).isEmpty();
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
