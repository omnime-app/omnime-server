package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

public class DeleteCategory {

    private final ScheduleCategoryRepository categories;

    public DeleteCategory(ScheduleCategoryRepository categories) {
        this.categories = categories;
    }

    /**
     * 사용자 생성 카테고리를 지운다. 그 카테고리를 쓰던 일정은 이 사용자의 {@code MEETING} 기본
     * 카테고리로 옮긴 뒤 지운다.
     */
    public void delete(UUID userId, UUID categoryId) {
        ScheduleCategory category = categories
                .findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        if (category.isBuiltIn()) {
            throw new BuiltInCategoryCannotBeDeletedException(categoryId);
        }

        // 가입 시 항상 시드되고 지울 수 없으므로 이 사용자에게 없을 수 없다.
        ScheduleCategory meeting = categories
                .findByUserIdAndBuiltInKey(userId, BuiltInCategory.MEETING)
                .orElseThrow(() -> new IllegalStateException("Meeting category missing for user: " + userId));

        categories.reassignSchedules(category.id(), meeting.id());
        categories.deleteById(category.id());
    }
}
