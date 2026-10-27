package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.ToIntFunction;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.CategoryTypeLoss;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;

import lombok.RequiredArgsConstructor;

/**
 * AI 변경 카드가 일정의 성격을 바꿀 때 무엇이 보이지 않게 되는지(카드의 빨간 줄) — 종류 바꾸기 확인 창과 같은 규칙이다
 * ({@link ScheduleCategoryTypeChangePlan#lossesOf}). 일정 하나만 보므로 하위 작업은 실제로 있을 때만 알린다(없는 것을 잃는다고 말하지
 * 않는다). 개인 일정의 성격은 종류라, 말한 종류 이름을 변경과 같은 규칙({@link CategoryNameLookup})으로 맞춰 그 종류의 성격을 읽는다.
 */
@RequiredArgsConstructor
public final class ScheduleKindChanges {

    private final CategoryNameLookup names;
    private final ScheduleCategoryRepository categories;
    private final ScheduleSteps steps;
    private final ToIntFunction<UUID> courseCount;

    /** 성격을 {@code from}에서 {@code to}로 바꾸면 사라지는 것({@link CategoryTypeLoss}의 이름). 같으면 비어 있다. */
    public List<String> dropsOf(Schedule schedule, String from, String to) {
        CategoryType before = typeOf(from).orElse(CategoryType.PLAIN);
        CategoryType after = typeOf(to).orElse(CategoryType.PLAIN);
        if (before == after) {
            return List.of();
        }
        return ScheduleCategoryTypeChangePlan.lossesOf(before, after, List.of(schedule), courseCount).stream()
                .filter(loss -> loss != CategoryTypeLoss.STEPS
                        || !steps.of(schedule.id()).isEmpty())
                .sorted()
                .map(CategoryTypeLoss::name)
                .toList();
    }

    /** 변경이 말한 종류 이름(또는 성격 이름)이 가리킬 이 사람의 종류의 성격. 못 맞추면 비어 있다. */
    public Optional<String> personalKindNamed(UUID userId, String name) {
        return names.categoryNamed(userId, name)
                .flatMap(id -> categories.findByIdAndUserId(id, userId))
                .map(ScheduleCategory::type)
                .map(CategoryType::name);
    }

    private static Optional<CategoryType> typeOf(String name) {
        if (name == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(CategoryType.valueOf(name.strip().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException unknown) {
            return Optional.empty();
        }
    }
}
