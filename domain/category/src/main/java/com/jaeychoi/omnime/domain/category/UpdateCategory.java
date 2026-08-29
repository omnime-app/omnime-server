package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

/** 이름·색 수정. 기본 카테고리도 대상이다 — 삭제만 막혀 있다({@code DeleteCategory} 참고). */
public class UpdateCategory {

    private final ScheduleCategoryRepository categories;

    public UpdateCategory(ScheduleCategoryRepository categories) {
        this.categories = categories;
    }

    public ScheduleCategory update(UUID userId, UUID categoryId, CategoryUpdate update) {
        ScheduleCategory current = categories
                .findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        if (update.name() != null
                && !update.name().equals(current.name())
                && categories.existsByUserIdAndName(userId, update.name())) {
            throw new CategoryNameAlreadyExistsException(update.name());
        }

        return categories.save(current.applying(update));
    }
}
