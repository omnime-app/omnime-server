package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepRename;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.StepEditsNothingToApplyException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.SetScheduleStepDone;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * 말로 고친 하위 작업이 목록에 어떻게 얹히는지. 줄은 <b>반영하는 순간의 목록에서</b> 제목으로 다시 찾는다.
 */
class ProposalScheduleStepEditsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-23T00:00:00Z"), ZoneOffset.UTC);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleStepChecks checks = new InMemoryScheduleStepChecks();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ReplaceScheduleSteps replace =
            new ReplaceScheduleSteps(schedules, steps, checks, userId -> 10, 40, CLOCK);
    private final ScheduleSharingParts sharing = ScheduleSharingParts.over(schedules);
    private final ProposalScheduleMutator mutator = new ProposalScheduleMutator(
            new GetSchedule(schedules),
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            new DeleteSchedule(schedules),
            new ListScheduleSteps(steps, checks),
            replace,
            overrides,
            new ReviseOccurrence(overrides),
            new CancelOccurrence(overrides),
            userId -> java.time.ZoneId.of("Asia/Seoul"),
            CLOCK,
            sharing.access(),
            sharing.update(),
            sharing.edit(),
            sharing.courseEditor());

    @Test
    void renamesRemovesChecksAndAddsInOneSave() {
        Schedule target = given();
        List<ScheduleStep> start = replace.replace(USER_ID, target.id(), List.of("자료조사", "슬라이드", "빨래"));
        new SetScheduleStepDone(schedules, steps, checks, overrides, CLOCK)
                .set(USER_ID, target.id(), start.get(1).id(), true);

        mutator.editSteps(
                edit(
                        new StepEdits(
                                List.of(new StepRename("슬라이드", "슬라이드 초안")), List.of("빨래"), List.of("자료조사"), List.of()),
                        List.of("리허설")),
                target.id());

        assertThat(steps.of(target.id()))
                .extracting(ScheduleStep::title, ScheduleStep::isDone)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("자료조사", true),
                        org.assertj.core.groups.Tuple.tuple("슬라이드 초안", true),
                        org.assertj.core.groups.Tuple.tuple("리허설", false));
    }

    /**
     * 반복 일정의 "리허설 완료로"는 지금 회차의 체크로 적힌다. 목록은 계열이 함께 쓰고, 다른 회차의 체크는 그대로다 — 예전에는
     * 계열 칸 하나라 모든 회차가 체크됐다. CLOCK은 9/23(수) 서울 오전이라 매일 반복의 지금 회차는 그날이다.
     */
    @Test
    void checksTheCurrentOccurrenceOfARecurringSchedule() {
        OffsetDateTime at = OffsetDateTime.parse("2026-09-20T10:00+09:00");
        Schedule daily = schedules.given(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "발표 연습",
                        null,
                        at,
                        at,
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence.DAILY,
                        null)));
        replace.replace(USER_ID, daily.id(), List.of("리허설", "피드백"));

        mutator.editSteps(edit(new StepEdits(List.of(), List.of(), List.of("리허설"), List.of()), List.of()), daily.id());

        java.time.LocalDate today = java.time.LocalDate.of(2026, 9, 23);
        assertThat(new ListScheduleSteps(steps, checks).forOccurrence(daily, today))
                .extracting(ScheduleStep::title, ScheduleStep::isDone)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("리허설", true),
                        org.assertj.core.groups.Tuple.tuple("피드백", false));
        assertThat(new ListScheduleSteps(steps, checks).forOccurrence(daily, today.plusDays(1)))
                .noneMatch(ScheduleStep::isDone);
        assertThat(steps.of(daily.id())).noneMatch(ScheduleStep::isDone);
    }

    /** 제안이 기다리는 동안 그 줄을 지웠다. 반영할 것이 없다고 알린다 — 조용히 성공하지 않는다. */
    @Test
    void saysSoWhenTheLinesAreGone() {
        Schedule target = given();
        replace.replace(USER_ID, target.id(), List.of("자료조사"));

        assertThatThrownBy(() -> mutator.editSteps(
                        edit(new StepEdits(List.of(), List.of("빨래"), List.of(), List.of()), List.of()), target.id()))
                .isInstanceOf(StepEditsNothingToApplyException.class);
    }

    private static ScheduleProposal edit(StepEdits edits, List<String> additions) {
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.EDIT_STEPS,
                        List.of(),
                        List.of(),
                        null,
                        0.95,
                        false,
                        "발표 준비 하위 작업 고쳐줘",
                        List.of(),
                        ScheduleDraft.empty(),
                        InterpretationTrace.unknown(),
                        additions,
                        edits,
                        null,
                        0)
                .accepted();
    }

    private Schedule given() {
        OffsetDateTime at = OffsetDateTime.parse("2026-09-24T10:00+09:00");
        return schedules.given(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "발표 준비",
                        null,
                        at,
                        at,
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
    }
}
