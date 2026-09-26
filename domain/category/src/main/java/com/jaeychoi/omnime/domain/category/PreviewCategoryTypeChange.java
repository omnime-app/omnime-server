package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 아무것도 바꾸지 않고 무슨 일이 일어날지만 돌려준다. 확인 창의 재료다. */
@RequiredArgsConstructor
public class PreviewCategoryTypeChange {

    private final ScheduleCategoryRepository categories;
    private final CategoryTypeChangePlan plan;

    public CategoryTypeChangeEffects preview(UUID userId, UUID categoryId, CategoryType requested) {
        CategoryType to = requested.canonical();
        ScheduleCategory current = categories
                .findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        return current.type() == to
                ? CategoryTypeChangeEffects.nothing()
                : plan.preview(userId, categoryId, current.type(), to);
    }
}
