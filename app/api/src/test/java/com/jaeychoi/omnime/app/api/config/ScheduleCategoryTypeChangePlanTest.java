package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.CategoryTypeChangeEffects;
import com.jaeychoi.omnime.domain.category.CategoryTypeLoss;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 성격을 바꿀 때 일정 정리. 작업을 할 일에 합친 뒤(2026-09-26)로는 **할 일에서 다른 성격으로 갈 때** 하위 작업이 메모로
 * 옮겨진다 — 하위 작업은 할 일에서만 보인다.
 */
class ScheduleCategoryTypeChangePlanTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID CATEGORY = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final ScheduleCategoryTypeChangePlan plan =
            new ScheduleCategoryTypeChangePlan(schedules, steps, new TransactionTemplate(new NoTransactions()));

    @Test
    void movesATodosStepsIntoTheMemoWhenItBecomesPlain() {
        Schedule report = schedules.save(Schedule.create(USER, input("보고서", "초안은 금요일까지")));
        steps.replace(report.id(), List.of(step(report, "자료 모으기", true), step(report, "쓰기", false)));

        CategoryTypeChangeEffects effects = plan.preview(USER, CATEGORY, CategoryType.TODO, CategoryType.PLAIN);
        plan.apply(USER, CATEGORY, CategoryType.TODO, CategoryType.PLAIN, null);

        assertThat(effects.movesToDescription()).isEqualTo(2);
        assertThat(effects.loses()).contains(CategoryTypeLoss.STEPS, CategoryTypeLoss.CHECK);
        assertThat(steps.of(report.id())).isEmpty();
        assertThat(schedules.findById(report.id()).orElseThrow().description())
                .isEqualTo("초안은 금요일까지\n\n—— 단계 (1/2)\n☑︎ 자료 모으기\n☐ 쓰기");
    }

    @Test
    void keepsTheStepsWhenSomethingBecomesATodo() {
        Schedule report = schedules.save(Schedule.create(USER, input("보고서", null)));

        CategoryTypeChangeEffects effects = plan.preview(USER, CATEGORY, CategoryType.PLAIN, CategoryType.TODO);

        assertThat(effects.movesToDescription()).isZero();
        assertThat(effects.loses()).doesNotContain(CategoryTypeLoss.STEPS);
        assertThat(report).isNotNull();
    }

    /** 여정은 날짜로만 잡는다. 시각이 있던 일정은 그 날짜들의 하루 종일이 된다(2026-09-27 결정). */
    @Test
    void aTimedScheduleBecomesAWholeDayWhenItsCategoryBecomesAnItinerary() {
        Schedule outing = schedules.save(Schedule.create(USER, input("성수 나들이", null)));

        CategoryTypeChangeEffects effects = plan.preview(USER, CATEGORY, CategoryType.PLAIN, CategoryType.ITINERARY);
        plan.apply(USER, CATEGORY, CategoryType.PLAIN, CategoryType.ITINERARY, null);

        Schedule changed = schedules.findById(outing.id()).orElseThrow();
        assertThat(changed.allDay()).isTrue();
        assertThat(changed.startAt()).isEqualTo(OffsetDateTime.parse("2026-09-28T00:00:00+09:00"));
        assertThat(changed.endAt()).isEqualTo(OffsetDateTime.parse("2026-09-29T00:00:00+09:00"));
        assertThat(effects.loses()).doesNotContain(CategoryTypeLoss.RECURRENCE);
    }

    /** 반복 계열은 첫 회차 하나로 남는다. 잃는 것을 확인 창이 말해야 한다. */
    @Test
    void aRepeatingScheduleStopsRepeatingAndTheConfirmationSaysSo() {
        Schedule weekly = schedules.save(Schedule.create(USER, repeating("주말 나들이", ScheduleRecurrence.WEEKLY)));

        CategoryTypeChangeEffects effects = plan.preview(USER, CATEGORY, CategoryType.PLAIN, CategoryType.ITINERARY);
        plan.apply(USER, CATEGORY, CategoryType.PLAIN, CategoryType.ITINERARY, null);

        assertThat(effects.loses()).contains(CategoryTypeLoss.RECURRENCE);
        assertThat(schedules.findById(weekly.id()).orElseThrow().recurrence()).isEqualTo(ScheduleRecurrence.NONE);
    }

    /** 할 일에서 오면 하위 작업은 지금처럼 메모로 옮기고, 그 위에 여정의 모양을 입힌다. */
    @Test
    void aTodosStepsStillMoveToTheMemoOnTheWayToAnItinerary() {
        Schedule packing = schedules.save(Schedule.create(USER, input("짐 싸기", null)));
        steps.replace(packing.id(), List.of(step(packing, "여권", false)));

        plan.apply(USER, CATEGORY, CategoryType.TODO, CategoryType.ITINERARY, null);

        Schedule changed = schedules.findById(packing.id()).orElseThrow();
        assertThat(changed.description()).isEqualTo("—— 단계 (0/1)\n☐ 여권");
        assertThat(changed.allDay()).isTrue();
        assertThat(steps.of(packing.id())).isEmpty();
    }

    /** 여정에서 나가면 코스가 보이지 않게 된다고 알린다. 코스가 없으면 말하지 않는다. */
    @Test
    void leavingAnItinerarySaysTheCourseWillBeHiddenOnlyWhenThereIsOne() {
        Schedule trip = schedules.save(Schedule.create(USER, input("제주 여행", null)));
        ScheduleCategoryTypeChangePlan withCourse = new ScheduleCategoryTypeChangePlan(
                schedules,
                steps,
                new TransactionTemplate(new NoTransactions()),
                scheduleId -> scheduleId.equals(trip.id()) ? 3 : 0);

        assertThat(withCourse
                        .preview(USER, CATEGORY, CategoryType.ITINERARY, CategoryType.PLAIN)
                        .loses())
                .contains(CategoryTypeLoss.COURSE_HIDDEN);
        assertThat(plan.preview(USER, CATEGORY, CategoryType.ITINERARY, CategoryType.PLAIN)
                        .loses())
                .doesNotContain(CategoryTypeLoss.COURSE_HIDDEN);
    }

    /** 근무는 반복하지 않는다. 반복 계열은 첫 회차 하나로 남고, 시각은 그대로다(여정과 달리 하루 종일로 접지 않는다). */
    @Test
    void aRepeatingScheduleStopsRepeatingWhenItsCategoryBecomesAShift() {
        Schedule weekly = schedules.save(Schedule.create(USER, repeating("주말 알바", ScheduleRecurrence.WEEKLY)));

        CategoryTypeChangeEffects effects = plan.preview(USER, CATEGORY, CategoryType.PLAIN, CategoryType.SHIFT);
        plan.apply(USER, CATEGORY, CategoryType.PLAIN, CategoryType.SHIFT, null);

        Schedule changed = schedules.findById(weekly.id()).orElseThrow();
        assertThat(effects.loses()).contains(CategoryTypeLoss.RECURRENCE).doesNotContain(CategoryTypeLoss.SHIFT_HIDDEN);
        assertThat(changed.recurrence()).isEqualTo(ScheduleRecurrence.NONE);
        assertThat(changed.allDay()).isFalse();
        assertThat(changed.startAt()).isEqualTo(weekly.startAt());
    }

    /** 근무에서 나가면 약칭이 보이지 않게 된다고 알린다. 지우지 않으니 되돌리면 다시 보인다. 빈 종류면 말하지 않는다. */
    @Test
    void leavingAShiftSaysTheShiftCodeWillBeHiddenOnlyWhenThereIsASchedule() {
        assertThat(plan.preview(USER, CATEGORY, CategoryType.SHIFT, CategoryType.PLAIN)
                        .loses())
                .doesNotContain(CategoryTypeLoss.SHIFT_HIDDEN);

        schedules.save(Schedule.create(USER, input("근무", null)));

        assertThat(plan.preview(USER, CATEGORY, CategoryType.SHIFT, CategoryType.PLAIN)
                        .loses())
                .contains(CategoryTypeLoss.SHIFT_HIDDEN);
    }

    private static NewSchedule repeating(String title, ScheduleRecurrence recurrence) {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-26T10:00:00+09:00");
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusHours(8),
                false,
                "Asia/Seoul",
                null,
                null,
                CATEGORY,
                List.of(),
                recurrence,
                null);
    }

    private static NewSchedule input(String title, String notes) {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T09:00:00+09:00");
        return new NewSchedule(
                title,
                notes,
                startAt,
                startAt.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                CATEGORY,
                List.of(),
                null,
                null);
    }

    private static ScheduleStep step(Schedule schedule, String title, boolean done) {
        return new ScheduleStep(
                UUID.randomUUID(), title, 0, done ? OffsetDateTime.parse("2026-09-26T00:00:00Z") : null);
    }

    /** 트랜잭션이 없는 대역. 대역 저장소는 한 번에 적힌다. */
    private static final class NoTransactions extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    }
}
