package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ChangeCategoryTypeTest {

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final RecordingPlan plan = new RecordingPlan();
    private final ChangeCategoryType changeType = new ChangeCategoryType(categories, plan);
    private final UUID userId = UUID.randomUUID();

    private ScheduleCategory given(CategoryType type) {
        return categories.save(ScheduleCategory.createUserCategory(userId, "운동", "#1AA6AD", type, 0));
    }

    @Test
    void changesTheTypeAndTidiesTheSchedules() {
        ScheduleCategory category = given(CategoryType.CHALLENGE);

        ScheduleCategory changed = changeType.change(userId, category.id(), CategoryType.TODO, null);

        assertThat(changed.type()).isEqualTo(CategoryType.TODO);
        assertThat(plan.applied).containsExactly("CHALLENGE→TODO");
    }

    /// 정리를 돌리면 단계가 메모로 옮겨지는 일이 공짜로 일어난다.
    @Test
    void doesNothingWhenTheTypeIsAlreadyWhatWasAsked() {
        ScheduleCategory category = given(CategoryType.TODO);

        changeType.change(userId, category.id(), CategoryType.TODO, null);

        assertThat(plan.applied).isEmpty();
    }

    /// 매일로 넣었는데 주 2회였던 사람은 매일 체크칸을 보게 된다.
    @Test
    void refusesToGuessARecurrenceWhenChallengeNeedsOne() {
        ScheduleCategory category = given(CategoryType.TODO);
        plan.needsRecurrence = true;

        assertThatThrownBy(() -> changeType.change(userId, category.id(), CategoryType.CHALLENGE, null))
                .isInstanceOf(RecurrenceRequiredException.class);
        assertThat(plan.applied).isEmpty();
    }

    /** 모르는 반복은 옮길 일정이 없어도 거절한다. 전에는 일정 수에 따라 성공과 500으로 갈렸다. */
    @Test
    void refusesARecurrenceChallengesDoNotUse() {
        ScheduleCategory category = given(CategoryType.TODO);

        assertThatThrownBy(() -> changeType.change(userId, category.id(), CategoryType.CHALLENGE, "HOURLY"))
                .isInstanceOf(InvalidChallengeRecurrenceException.class);
        assertThatThrownBy(() -> changeType.change(userId, category.id(), CategoryType.CHALLENGE, "NONE"))
                .isInstanceOf(InvalidChallengeRecurrenceException.class);
        assertThat(plan.applied).isEmpty();
    }

    @Test
    void acceptsTheRecurrenceTheAppAskedFor() {
        ScheduleCategory category = given(CategoryType.TODO);
        plan.needsRecurrence = true;

        changeType.change(userId, category.id(), CategoryType.CHALLENGE, "WEEKLY");

        assertThat(plan.applied).containsExactly("TODO→CHALLENGE");
        assertThat(plan.recurrence).isEqualTo("WEEKLY");
    }

    @Test
    void refusesAnotherPersonsCategory() {
        ScheduleCategory category = given(CategoryType.TODO);

        assertThatThrownBy(() -> changeType.change(UUID.randomUUID(), category.id(), CategoryType.TODO, null))
                .isInstanceOf(CategoryNotFoundException.class);
    }

    @Test
    void previewChangesNothing() {
        ScheduleCategory category = given(CategoryType.TODO);
        plan.effects = new CategoryTypeChangeEffects(3, 11, false, Set.of(CategoryTypeLoss.STEPS));

        CategoryTypeChangeEffects effects =
                new PreviewCategoryTypeChange(categories, plan).preview(userId, category.id(), CategoryType.PLAIN);

        assertThat(effects.affected()).isEqualTo(3);
        assertThat(effects.movesToDescription()).isEqualTo(11);
        assertThat(plan.applied).isEmpty();
    }

    @Test
    void previewOfTheSameTypeIsNothing() {
        ScheduleCategory category = given(CategoryType.TODO);

        CategoryTypeChangeEffects effects =
                new PreviewCategoryTypeChange(categories, plan).preview(userId, category.id(), CategoryType.TODO);

        assertThat(effects.affected()).isZero();
        assertThat(effects.loses()).isEmpty();
    }

    /** 일정이 든 종류는 근무로 바꿀 수 없다 — 그 일정들에는 근무 시간대가 없다. 미리 보기도 같은 규칙으로 막힘을 알린다. */
    @Test
    void refusesTurningACategoryWithSchedulesIntoAShiftCategory() {
        ScheduleCategory category = given(CategoryType.PLAIN);
        plan.effects = new CategoryTypeChangeEffects(2, 0, false, Set.of(CategoryTypeLoss.CHECK));

        assertThatThrownBy(() -> changeType.change(userId, category.id(), CategoryType.SHIFT, null))
                .isInstanceOf(ShiftTypeChangeHasSchedulesException.class);
        assertThat(plan.applied).isEmpty();
        assertThat(categories
                        .findByIdAndUserId(category.id(), userId)
                        .orElseThrow()
                        .type())
                .isEqualTo(CategoryType.PLAIN);
        assertThat(new PreviewCategoryTypeChange(categories, plan)
                        .preview(userId, category.id(), CategoryType.SHIFT)
                        .blocksChangeTo(CategoryType.SHIFT))
                .isTrue();
        assertThat(plan.effects.blocksChangeTo(CategoryType.TODO))
                .as("다른 성격은 그대로")
                .isFalse();
    }

    @Test
    void turnsAnEmptyCategoryIntoAShiftCategory() {
        ScheduleCategory category = given(CategoryType.PLAIN);

        ScheduleCategory changed = changeType.change(userId, category.id(), CategoryType.SHIFT, null);

        assertThat(changed.type()).isEqualTo(CategoryType.SHIFT);
        assertThat(plan.applied).containsExactly("PLAIN→SHIFT");
    }

    private static final class RecordingPlan implements CategoryTypeChangePlan {
        private final List<String> applied = new ArrayList<>();
        private boolean needsRecurrence;
        private String recurrence;
        private CategoryTypeChangeEffects effects = CategoryTypeChangeEffects.nothing();

        @Override
        public CategoryTypeChangeEffects preview(UUID userId, UUID categoryId, CategoryType from, CategoryType to) {
            return needsRecurrence ? new CategoryTypeChangeEffects(1, 0, true, Set.of()) : effects;
        }

        @Override
        public void apply(UUID userId, UUID categoryId, CategoryType from, CategoryType to, String recurrence) {
            applied.add(from + "→" + to);
            this.recurrence = recurrence;
        }
    }
}
