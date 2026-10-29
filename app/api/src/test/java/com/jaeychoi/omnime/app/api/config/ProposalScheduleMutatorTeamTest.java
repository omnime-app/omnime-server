package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ReviseCourse;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChangeNotices;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * 모임 일정을 겨눈 AI 제안. 소유자의 길도 앱의 수정과 같이 모임 상태를 본다 — 끝난 모임이면 고치기·하위 작업·취소 모두 403
 * {@code SCHEDULE_READ_ONLY}이고, 삭제 대기 모임의 일정은 없는 일정이다.
 */
class ProposalScheduleMutatorTeamTest {

    private static final Instant NOW = Instant.parse("2026-09-28T01:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members, records, teams);
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleStepChecks checks = new InMemoryScheduleStepChecks();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final UpdateSchedule updateSchedule =
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll());
    private final ReplaceScheduleSteps replace =
            new ReplaceScheduleSteps(schedules, steps, checks, userId -> 10, 40, CLOCK);
    private final TeamScheduleChanges changes =
            new TeamScheduleChanges(records, members, TeamScheduleChangeNotices.NONE, CLOCK);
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
            new UpdateSharedSchedule(access, schedules, updateSchedule, members, CLOCK, changes),
            new EditSharedSchedule(access, members, CLOCK, records, changes),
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
                    TransactionOperations.withoutTransaction()),
            changes);

    private final Schedule meeting = schedules.save(Schedule.create(OWNER, meeting()));
    private final UUID team = teams.team("디자인팀", OWNER);

    {
        records.attach(meeting.id(), OWNER, team, TeamAudience.SELECTED, true);
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);
    }

    @Test
    void appliesTheOwnersChangeWhileTheTeamIsActive() {
        mutator.update(renaming(OWNER, "디자인 리뷰"), meeting.id());

        assertThat(schedules
                        .findByIdAndUserId(meeting.id(), OWNER)
                        .orElseThrow()
                        .title())
                .isEqualTo("디자인 리뷰");
    }

    /** AI가 옮긴 시각도 앱의 수정처럼 다시 묻는다 — 주인이 받아들이면 참여자에게, 참여자가 받아들이면 그 사람은 빼고. */
    @Test
    void asksParticipantsAgainWhenAnAcceptedChangeMovesTheTime() {
        mutator.update(shifting(OWNER, 60), meeting.id());

        assertThat(records.requestsOf(meeting.id(), EDITOR)).singleElement().satisfies(request -> {
            assertThat(request.kind()).isEqualTo(TeamRequestKind.RECONFIRM);
            assertThat(request.status()).isEqualTo(TeamRequestStatus.PENDING);
            assertThat(request.coversSeries()).isTrue();
        });
        assertThat(records.requestsOf(meeting.id(), OWNER)).isEmpty();
    }

    @Test
    void asksAboutOneOccurrenceWhenTheOwnerAcceptsAThisOnlyChange() {
        Schedule weekly = schedules.save(Schedule.create(OWNER, weekly()));
        records.attach(weekly.id(), OWNER, team, TeamAudience.SELECTED, true);
        members.join(weekly.id(), EDITOR, ScheduleRole.EDITOR);
        LocalDate second = LocalDate.parse("2026-10-01");

        mutator.update(shifting(OWNER, 60), weekly.id(), new ConfirmedScheduleMutator.Occurrence(true, second));

        assertThat(records.requestsOf(weekly.id(), EDITOR))
                .singleElement()
                .satisfies(request -> assertThat(request.occurrenceDate()).isEqualTo(second));
    }

    /** 끝난 모임: 소유자가 받아들인 제안도 앱의 수정처럼 막힌다. 아무것도 적지 않는다. */
    @Test
    void refusesTheOwnersChangesOnceTheTeamHasEnded() {
        teams.changeStatus(team, TeamLifecycle.ARCHIVED);

        assertReadOnly(() -> mutator.update(renaming(OWNER, "끝난 뒤"), meeting.id()));
        assertReadOnly(() -> mutator.update(renaming(EDITOR, "끝난 뒤"), meeting.id()));
        assertReadOnly(() -> mutator.addSteps(adding(OWNER, List.of("자료 준비")), meeting.id()));
        assertReadOnly(() -> mutator.cancel(cancelling(OWNER), meeting.id()));
        assertThat(schedules
                        .findByIdAndUserId(meeting.id(), OWNER)
                        .orElseThrow()
                        .title())
                .isEqualTo("고객사 미팅");
        assertThat(new ListScheduleSteps(steps, checks).forSchedule(meeting.id()))
                .isEmpty();
    }

    /**
     * 근무표가 만든 근무는 AI가 id를 들고 와도 고치거나 지우거나 하위 작업을 붙이지 못한다 — 후보 목록에서 빠지는 것에 기대지 않고, 쓰기의 문
     * ({@code Schedule#applying}·{@code requireUserWritable})이 막는다. 권한 판단을 거치지 않는 유스케이스를 바로 불러도 같다.
     */
    @Test
    void refusesEveryAiWriteToARosterShiftEvenWithItsId() {
        UUID roster = UUID.randomUUID();
        Schedule shift = schedules.save(Schedule.create(OWNER, meeting()).asShiftOf(roster));
        records.attach(new ScheduleTeam(
                shift.id(),
                OWNER,
                team,
                TeamAudience.SELECTED,
                false,
                null,
                com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType.PLAIN,
                null,
                false,
                roster));

        assertRefused(() -> mutator.update(renaming(OWNER, "AI가 바꾼 근무"), shift.id()));
        assertRefused(() -> mutator.addSteps(adding(OWNER, List.of("자료 준비")), shift.id()));
        assertRefused(() -> mutator.cancel(cancelling(OWNER), shift.id()));
        assertRefused(() -> updateSchedule.update(
                OWNER,
                shift.id(),
                new com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate(
                        "바로 고침", null, null, null, null, null, null, null, null, false, null, null, null, false)));
        assertRefused(() -> new DeleteSchedule(schedules)
                .delete(OWNER, shift.id(), com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia.PROPOSAL));
        assertRefused(() -> replace.replace(OWNER, shift.id(), List.of("바로 붙임")));

        Schedule kept = schedules.findByIdAndUserId(shift.id(), OWNER).orElseThrow();
        assertThat(kept.title()).isEqualTo("고객사 미팅");
        assertThat(new ListScheduleSteps(steps, checks).forSchedule(shift.id())).isEmpty();
        // 자기 알림만은 받는다 — 내용이 같고 알림만 다른 수정.
        assertThat(updateSchedule
                        .update(
                                OWNER,
                                shift.id(),
                                new com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate(
                                        kept.title(),
                                        null,
                                        kept.startAt(),
                                        kept.endAt(),
                                        false,
                                        "Asia/Seoul",
                                        null,
                                        null,
                                        null,
                                        false,
                                        List.of(30),
                                        null,
                                        null,
                                        false))
                        .reminderMinutesBeforeList())
                .containsExactly(30);
    }

    private static void assertRefused(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfAny(
                        com.jaeychoi.omnime.domain.schedule.exception.ReadOnlyScheduleException.class,
                        SchedulePermissionDeniedException.class);
    }

    /** 삭제 대기 모임의 일정은 AI에게도 없는 일정이다. */
    @Test
    void treatsAHiddenTeamScheduleAsGone() {
        records.hide(meeting.id(), NOW);

        assertThatThrownBy(() -> mutator.update(renaming(OWNER, "숨긴 뒤"), meeting.id()))
                .isInstanceOf(ScheduleTargetGoneException.class);
        assertThatThrownBy(() -> mutator.cancel(cancelling(OWNER), meeting.id()))
                .isInstanceOf(ScheduleTargetGoneException.class);
        assertThat(schedules.findByIdAndUserId(meeting.id(), OWNER)).isPresent();
    }

    /** 주인이 확인한 취소는 앱의 삭제와 같은 길이다 — 참여자에게 "일정이 삭제됐어요"가 간다. */
    @Test
    void tellsParticipantsWhenTheOwnersCancelDeletesATeamSchedule() {
        List<List<UUID>> told = new ArrayList<>();
        TeamScheduleEvents events = new TeamScheduleEvents() {
            @Override
            public void requested(ScheduleTeam team, List<TeamScheduleRequest> invites) {}

            @Override
            public void declined(ScheduleTeam team, TeamScheduleRequest answer) {}

            @Override
            public void rejoined(ScheduleTeam team, TeamScheduleRequest invite) {}

            @Override
            public void left(ScheduleTeam team, UUID userId, Instant at) {}

            @Override
            public void applied(ScheduleTeam team, TeamScheduleRequest application) {}

            @Override
            public void applicationDecided(ScheduleTeam team, TeamScheduleRequest application) {}

            @Override
            public void deleted(ScheduleTeam team, String title, UUID actor, List<UUID> joined, Instant at) {
                told.add(joined);
            }

            @Override
            public void managerAssigned(ScheduleTeam team, Instant at) {}
        };
        DeleteSchedule delete = new DeleteSchedule(schedules);
        ProposalScheduleMutator telling = new ProposalScheduleMutator(
                new GetSchedule(schedules),
                updateSchedule,
                delete,
                new ListScheduleSteps(steps, checks),
                replace,
                overrides,
                new ReviseOccurrence(overrides),
                new CancelOccurrence(overrides),
                userId -> ZoneId.of("Asia/Seoul"),
                CLOCK,
                access,
                new UpdateSharedSchedule(access, schedules, updateSchedule, members, CLOCK, changes),
                new EditSharedSchedule(access, members, CLOCK, records, changes),
                null,
                changes,
                RecordScheduleEdit.none(),
                null,
                ProposalSettingWriter.NONE,
                new DeleteOrLeaveSchedule(access, delete, members, AfterSomeoneLeft.nothing(), records, events, CLOCK));

        telling.cancel(cancelling(OWNER), meeting.id());

        assertThat(schedules.findByIdAndUserId(meeting.id(), OWNER)).isEmpty();
        assertThat(told).containsExactly(List.of(EDITOR));
    }

    private static void assertReadOnly(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.READ_ONLY));
    }

    private ScheduleProposal renaming(UUID userId, String newTitle) {
        return pending(userId, ProposalType.UPDATE, draftRenaming(newTitle), List.of())
                .accepted();
    }

    private ScheduleProposal shifting(UUID userId, int minutes) {
        return pending(userId, ProposalType.UPDATE, draftShifting(minutes), List.of())
                .accepted();
    }

    private static ScheduleDraft draftShifting(int minutes) {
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
                minutes,
                null,
                null);
    }

    private static NewSchedule weekly() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-24T15:00:00+09:00");
        return new NewSchedule(
                "주간 회의",
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.WEEKLY,
                null);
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
