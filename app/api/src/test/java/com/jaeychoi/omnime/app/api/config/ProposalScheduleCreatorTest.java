package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleAcceptChoices;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 수락된 제안이 확정 일정이 될 때 무엇이 넘어가는지. 반복은 여기서 끊기기 쉬웠다 — 제안 테이블에
 * 자리가 없던 동안 이 매핑이 {@code NONE}을 상수로 넣고 있었다.
 */
class ProposalScheduleCreatorTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();

    /** 시간대만 있으면 되는 사용자 하나. */
    private final InMemoryUsers users =
            InMemoryUsers.with(new User(USER_ID, Nickname.of("오늘의나"), ZoneId.of("Asia/Seoul")));

    private final ProposalScheduleCreator creator = new ProposalScheduleCreator(
            new CreateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            new GetUserProfile(users),
            noOrigin(),
            categories,
            new ReplaceScheduleSteps(
                    schedules,
                    steps,
                    new InMemoryScheduleStepChecks(),
                    userId -> 10,
                    40,
                    java.time.Clock.fixed(java.time.Instant.parse("2026-09-23T00:00:00Z"), java.time.ZoneOffset.UTC)));

    /** 이 테스트가 보는 것은 초안이 일정으로 옮겨지는 매핑이다. 출처 조회는 그 매핑에 관여하지 않는다. */
    private static ProposalOriginLookup noOrigin() {
        return new ProposalOriginLookup(null, null, null, null) {
            @Override
            ScheduleOrigin of(ScheduleProposal proposal) {
                return ScheduleOrigin.none();
            }
        };
    }

    @Test
    void carriesTheRecurrenceIntoTheConfirmedSchedule() {
        creator.createFrom(proposal(DraftRecurrence.WEEKLY, START_AT.plusMonths(3)), ScheduleAcceptChoices.none());

        assertThat(schedules.saved()).singleElement().satisfies(schedule -> {
            assertThat(schedule.recurrence()).isEqualTo(ScheduleRecurrence.WEEKLY);
            assertThat(schedule.recurrenceEndAt()).isEqualTo(START_AT.plusMonths(3));
        });
    }

    /** 끝나지 않는 계열이다. 종료 시각을 지어내지 않는다. */
    @Test
    void leavesAnOpenEndedSeriesOpen() {
        creator.createFrom(proposal(DraftRecurrence.MONTHLY, null), ScheduleAcceptChoices.none());

        assertThat(schedules.saved()).singleElement().satisfies(schedule -> {
            assertThat(schedule.recurrence()).isEqualTo(ScheduleRecurrence.MONTHLY);
            assertThat(schedule.recurrenceEndAt()).isNull();
        });
    }

    @Test
    void aNonRecurringDraftStaysNonRecurring() {
        creator.createFrom(proposal(DraftRecurrence.NONE, null), ScheduleAcceptChoices.none());

        assertThat(schedules.saved()).singleElement().satisfies(schedule -> {
            assertThat(schedule.recurrence()).isEqualTo(ScheduleRecurrence.NONE);
            assertThat(schedule.recurrenceEndAt()).isNull();
            assertThat(schedule.timezone()).as("AI는 시간대를 모르므로 사용자 프로필의 것을 쓴다").isEqualTo(ZoneId.of("Asia/Seoul"));
        });
    }

    /** 미리 알림은 초안에 없는 값이라 수락 화면에서 고른 것만 확정 일정에 실린다. */
    @Test
    void carriesTheChosenRemindersIntoTheConfirmedSchedule() {
        creator.createFrom(
                proposal(DraftRecurrence.NONE, null), new ScheduleAcceptChoices(null, List.of(0, 30, 1440), null));

        assertThat(schedules.saved())
                .singleElement()
                .extracting(Schedule::reminderMinutesBeforeList)
                .isEqualTo(List.of(0, 30, 1440));
    }

    /** 고르지 않으면 알림 없는 일정이다. 서버가 기본값을 끼워 넣지 않는다. */
    @Test
    void aScheduleAcceptedWithoutRemindersHasNone() {
        creator.createFrom(proposal(DraftRecurrence.NONE, null), ScheduleAcceptChoices.none());

        assertThat(schedules.saved())
                .singleElement()
                .extracting(Schedule::reminderMinutesBeforeList)
                .isEqualTo(List.of());
    }

    /** 할 일 성격 종류를 고르면 함께 말한 하위 작업이 그 일정에 생긴다(작업은 할 일에 합쳤다). */
    @Test
    void aTodoCategoryKeepsTheSpokenSteps() {
        ScheduleCategory todo =
                categories.save(ScheduleCategory.createUserCategory(USER_ID, "할 일", "#21B273", CategoryType.TODO, 0));

        UUID created = creator.createFrom(withSteps("자료조사", "리허설"), ScheduleAcceptChoices.ofCategory(todo.id()));

        assertThat(steps.of(created)).extracting(ScheduleStep::title).containsExactly("자료조사", "리허설");
    }

    /**
     * AI는 작업이라고 봤어도 사용자가 다른 종류를 고르면 하위 작업이 보일 자리가 없다. 버리지 않고 메모로 보낸다 —
     * 성격을 할 일에서 딴 데로 바꿀 때와 같은 모양이다.
     */
    @Test
    void anotherCategoryNotesTheStepsInstead() {
        ScheduleCategory plain =
                categories.save(ScheduleCategory.createUserCategory(USER_ID, "회의", "#6366F2", CategoryType.PLAIN, 0));

        UUID created = creator.createFrom(withSteps("자료조사", "리허설"), ScheduleAcceptChoices.ofCategory(plain.id()));

        assertThat(steps.of(created)).isEmpty();
        assertThat(schedules.saved())
                .singleElement()
                .extracting(Schedule::description)
                .isEqualTo("—— 하위 작업\n☐ 자료조사\n☐ 리허설");
    }

    private static ScheduleProposal withSteps(String... titles) {
        ScheduleDraft draft = new ScheduleDraft(
                "발표 준비", START_AT, null, null, null, null, true, null, null, null, null, null, null, null, null);
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.CREATE,
                        null,
                        null,
                        null,
                        0.92,
                        false,
                        "금요일까지 발표 준비: 자료조사, 리허설",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown(),
                        List.of(titles),
                        StepEdits.none(),
                        null,
                        0)
                .accepted();
    }

    private static ScheduleProposal proposal(DraftRecurrence recurrence, OffsetDateTime recurrenceEndAt) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                START_AT,
                null,
                null,
                null,
                START_AT.plusHours(1),
                null,
                "강남",
                null,
                null,
                null,
                recurrence,
                null,
                recurrenceEndAt,
                null);
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.CREATE,
                        null,
                        null,
                        null,
                        0.92,
                        false,
                        "매주 화요일 회의",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }
}
