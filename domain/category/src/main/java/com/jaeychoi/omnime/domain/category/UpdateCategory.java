package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 이름·색 수정. 가입 시드가 만든 카테고리도 사용자 소유라 같은 규칙으로 바꿀 수 있다. 성격은 바꾸지 않는다
 * ({@link CategoryUpdate}).
 */
@RequiredArgsConstructor
public class UpdateCategory {

    private final ScheduleCategoryRepository categories;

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
