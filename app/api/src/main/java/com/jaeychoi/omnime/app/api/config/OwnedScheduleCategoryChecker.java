package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleCategoryChecker;

import lombok.RequiredArgsConstructor;

/**
 * 수락 시 고른 카테고리의 소유권을 확인한다. {@code domain:interpretation}과 {@code domain:category}를
 * 함께 아는 곳은 {@code app:api}뿐이라 여기에 둔다.
 *
 * <p>없는 카테고리와 남의 카테고리를 구분하지 않고 둘 다 {@link CategoryNotFoundException}이다 —
 * 404로 존재 여부를 감추는 카테고리 API의 규칙을 그대로 따른다.
 */
@RequiredArgsConstructor
final class OwnedScheduleCategoryChecker implements ScheduleCategoryChecker {

    private final ScheduleCategoryRepository categories;

    @Override
    public void requireOwned(UUID userId, UUID categoryId) {
        if (categories.findByIdAndUserId(categoryId, userId).isEmpty()) {
            throw new CategoryNotFoundException(categoryId);
        }
    }
}
