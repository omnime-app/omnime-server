package com.jaeychoi.omnime.app.api.config;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.CategoryTypeChangeEffects;
import com.jaeychoi.omnime.domain.category.CategoryTypeChangePlan;
import com.jaeychoi.omnime.domain.category.CategoryTypeLoss;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;

/**
 * 성격을 바꿀 때 그 종류의 일정을 정리한다. {@code domain:category}와 {@code domain:schedule}을 함께
 * 아는 곳은 {@code app:api}뿐이라 여기에 둔다 — {@code ScheduleCategoryUsage}와 같은 꼴이다.
 *
 * <p><b>옮기는 것과 버리는 것을 가른다.</b> 단계는 메모로 옮기고 표에서 지운다(두 벌이 되면 한쪽을
 * 체크해도 다른 쪽이 안 바뀐다). 완료 기록은 <b>지우지 않는다</b> — 성격을 되돌리면 되살아나야 한다.
 */
final class ScheduleCategoryTypeChangePlan implements CategoryTypeChangePlan {

    /** 메모에 붙이는 머리글. **우리가 쓴 표식**이라 되돌릴 때 이 줄로 알아본다. */
    private static final String STEP_HEADING = "—— 단계";

    private final ScheduleRepository schedules;
    private final ScheduleSteps steps;
    private final TransactionTemplate transactionTemplate;
    /** 일정 하나의 코스 수. 여정에서 나갈 때 코스가 감춰진다고 알릴지 가른다. */
    private final ToIntFunction<UUID> courseCount;

    ScheduleCategoryTypeChangePlan(
            ScheduleRepository schedules,
            ScheduleSteps steps,
            TransactionTemplate transactionTemplate,
            ToIntFunction<UUID> courseCount) {
        this.schedules = schedules;
        this.steps = steps;
        this.transactionTemplate = transactionTemplate;
        this.courseCount = courseCount;
    }

    /** 코스를 모르는 조립(시험). */
    ScheduleCategoryTypeChangePlan(
            ScheduleRepository schedules, ScheduleSteps steps, TransactionTemplate transactionTemplate) {
        this(schedules, steps, transactionTemplate, scheduleId -> 0);
    }

    @Override
    public CategoryTypeChangeEffects preview(UUID userId, UUID categoryId, CategoryType from, CategoryType to) {
        List<Schedule> affected = schedules.findAllByCategoryId(userId, categoryId);
        int movedSteps = from == CategoryType.TODO ? countSteps(affected) : 0;

        return new CategoryTypeChangeEffects(
                affected.size(), movedSteps, needsRecurrence(affected, to), losses(from, to, affected));
    }

    /**
     * <b>한 단위로 일어난다.</b> 중간에 끊기면 성격은 할 일인데 단계가 그대로 남아 어느 화면에서도 볼
     * 수 없는 행이 된다.
     */
    @Override
    public void apply(UUID userId, UUID categoryId, CategoryType from, CategoryType to, String recurrence) {
        // `@Transactional`을 쓰지 않는 것은 이 클래스가 final이라서다 — 스프링이 CGLIB으로 감싸지 못해
        // 컨텍스트가 뜨지 않는다. 같은 까닭으로 `JpaScheduleSteps`도 템플릿을 쓴다.
        transactionTemplate.executeWithoutResult(status -> {
            for (Schedule schedule : schedules.findAllByCategoryId(userId, categoryId)) {
                reshape(schedule, from, to, recurrence);
            }
        });
    }

    /**
     * 일정 하나를 새 성격에 맞춘다 — 할 일에서 나가면 단계를 메모로 옮기고 지우며, 반복을 새 성격에 맞추고, 여정이면 날짜로만
     * 잡는다. 완료·체크 기록은 지우지 않는다. 부르는 쪽의 트랜잭션 안에서 부른다. 모임 일정의 성격 바꾸기도 이것을 쓴다 — 개인
     * 일정과 같은 규칙이다.
     */
    void reshape(Schedule schedule, CategoryType from, CategoryType to, String recurrence) {
        String description = from == CategoryType.TODO ? movedDescription(schedule) : null;
        ScheduleRecurrence newRecurrence = resolveRecurrence(schedule, to, recurrence);

        Schedule changed = description != null || newRecurrence != null
                ? schedule.applying(update(description, newRecurrence))
                : schedule;
        // 여정은 날짜로만 잡는다. 시각이 있던 일정은 그 날짜들의 하루 종일이 된다.
        if (to == CategoryType.ITINERARY) {
            changed = changed.asItinerary();
        }
        if (!changed.equals(schedule)) {
            schedules.save(changed);
        }
        if (from == CategoryType.TODO) {
            steps.replace(schedule.id(), List.of());
        }
    }

    /** 옮겨 적을 것이 없으면 메모를 건드리지 않는다. 빈 머리글만 남기면 사용자 글에 군더더기가 는다. */
    private String movedDescription(Schedule schedule) {
        List<ScheduleStep> stepList = steps.of(schedule.id());
        if (stepList.isEmpty()) {
            return null;
        }

        List<String> lines = new ArrayList<>();
        if (schedule.description() != null && !schedule.description().isBlank()) {
            lines.add(schedule.description());
            lines.add("");
        }
        long done = stepList.stream().filter(ScheduleStep::isDone).count();
        lines.add("%s (%d/%d)".formatted(STEP_HEADING, done, stepList.size()));
        // 체크한 것은 체크한 채로 적는다. 2/5까지 해놓고 바꿨는데 다 지워지면 일한 것이 없어진다.
        stepList.forEach(step -> lines.add((step.isDone() ? "☑︎ " : "☐ ") + step.title()));
        return String.join("\n", lines);
    }

    /**
     * 챌린지로 가면 받은 반복을, 기념일로 가면 매년을, 해낼 것·여정·근무로 가면 반복을 끊는다.
     *
     * <p>바꿀 것이 없으면 {@code null}이라 그 일정은 저장을 건너뛴다.
     */
    private ScheduleRecurrence resolveRecurrence(Schedule schedule, CategoryType to, String recurrence) {
        ScheduleRecurrence target =
                switch (to) {
                    case CHALLENGE -> recurrence == null ? null : ScheduleRecurrence.valueOf(recurrence);
                    case ANNIVERSARY -> ScheduleRecurrence.YEARLY;
                        // 반복하는 할 일의 지난 회차는 오늘로 넘어오지 않는다. 해낼 것으로 가면 회차를 하나로 만든다.
                    case TODO -> ScheduleRecurrence.NONE;
                        // 여정은 한 번 가는 나들이다. 반복 계열은 첫 회차 하나로 남는다.
                    case ITINERARY -> ScheduleRecurrence.NONE;
                        // 근무는 반복하지 않는다 — 날마다 다른 시간대를 고른다. 반복 계열은 첫 회차 하나로 남는다.
                    case SHIFT -> ScheduleRecurrence.NONE;
                    case PLAIN -> null;
                };
        return target == schedule.recurrence() ? null : target;
    }

    private ScheduleUpdate update(String description, ScheduleRecurrence recurrence) {
        return new ScheduleUpdate(
                null,
                description,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                recurrence,
                null,
                null,
                false,
                null,
                false);
    }

    /** 오는 쪽에 반복이 하나도 없으면 챌린지가 될 수 없다. 앱이 반복 고르개를 먼저 띄워야 한다. */
    private boolean needsRecurrence(List<Schedule> affected, CategoryType to) {
        return to == CategoryType.CHALLENGE
                && affected.stream().anyMatch(schedule -> schedule.recurrence() == ScheduleRecurrence.NONE);
    }

    private int countSteps(List<Schedule> affected) {
        return affected.stream()
                .mapToInt(schedule -> steps.of(schedule.id()).size())
                .sum();
    }

    private Set<CategoryTypeLoss> losses(CategoryType from, CategoryType to, List<Schedule> affected) {
        return lossesOf(from, to, affected, courseCount);
    }

    /** 성격을 바꾸면 보이지 않게 되는 것 — 종류 바꾸기 확인 창과 AI 변경 카드({@link ScheduleKindChanges})가 같은 규칙을 쓴다. */
    static Set<CategoryTypeLoss> lossesOf(
            CategoryType from, CategoryType to, List<Schedule> affected, ToIntFunction<UUID> courseCount) {
        Set<CategoryTypeLoss> loses = EnumSet.noneOf(CategoryTypeLoss.class);
        if (from == CategoryType.TODO) {
            loses.add(CategoryTypeLoss.STEPS);
        }
        if (from == CategoryType.CHALLENGE) {
            loses.add(CategoryTypeLoss.STREAK);
            loses.add(CategoryTypeLoss.RECURRENCE);
        }
        if (to == CategoryType.PLAIN
                || to == CategoryType.ANNIVERSARY
                || to == CategoryType.ITINERARY
                || to == CategoryType.SHIFT) {
            loses.add(CategoryTypeLoss.CHECK);
        }
        if ((to == CategoryType.ITINERARY || to == CategoryType.SHIFT)
                && affected.stream().anyMatch(schedule -> schedule.recurrence() != ScheduleRecurrence.NONE)) {
            loses.add(CategoryTypeLoss.RECURRENCE);
        }
        // 코스는 지우지 않는다 — 여정이 아니면 싣지 않을 뿐이라 다시 여정으로 바꾸면 그대로 보인다.
        if (from == CategoryType.ITINERARY
                && affected.stream().anyMatch(schedule -> courseCount.applyAsInt(schedule.id()) > 0)) {
            loses.add(CategoryTypeLoss.COURSE_HIDDEN);
        }
        // 근무 약칭도 지우지 않는다 — 근무가 아니면 싣지 않을 뿐이라 다시 근무로 바꾸면 그대로 보인다. 일정이 하나라도 있을
        // 때만 알린다(빈 종류에는 감출 것이 없다).
        if (from == CategoryType.SHIFT && !affected.isEmpty()) {
            loses.add(CategoryTypeLoss.SHIFT_HIDDEN);
        }
        if (from == CategoryType.ANNIVERSARY && to != CategoryType.CHALLENGE) {
            loses.add(CategoryTypeLoss.RECURRENCE);
        }
        return loses;
    }
}
