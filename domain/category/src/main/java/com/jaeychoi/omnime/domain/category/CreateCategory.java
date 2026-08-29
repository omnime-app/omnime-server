package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

public class CreateCategory {

    /** 기본 4개를 포함한 사용자당 최대 카테고리 수. */
    private static final int MAX_CATEGORIES_PER_USER = 20;

    private final ScheduleCategoryRepository categories;

    public CreateCategory(ScheduleCategoryRepository categories) {
        this.categories = categories;
    }

    public ScheduleCategory create(UUID userId, NewCategory input) {
        if (categories.existsByUserIdAndName(userId, input.name())) {
            throw new CategoryNameAlreadyExistsException(input.name());
        }

        long existingCount = categories.countByUserId(userId);
        if (existingCount >= MAX_CATEGORIES_PER_USER) {
            throw new CategoryLimitExceededException(userId);
        }

        ScheduleCategory category =
                ScheduleCategory.createUserCategory(userId, input.name(), input.color(), (int) existingCount);
        return categories.save(category);
    }
}
