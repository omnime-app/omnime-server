package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class DeleteCategory {

    private final ScheduleCategoryRepository categories;

    /**
     * 사용자 생성 카테고리를 지운다. 그 카테고리를 쓰던 일정은 무카테고리가 된다
     * ({@code schedules.category_id} 의 {@code ON DELETE SET NULL}).
     *
     * <p>다른 카테고리로 옮기지 않는다. 사용자가 지운 분류를 서버가 대신 골라주지 않는다.
     */
    public void delete(UUID userId, UUID categoryId) {
        ScheduleCategory category = categories
                .findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        if (category.isBuiltIn()) {
            throw new BuiltInCategoryCannotBeDeletedException(categoryId);
        }

        categories.deleteById(category.id());
    }
}
