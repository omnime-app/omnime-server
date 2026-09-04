package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleCategoryChecker;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;

import lombok.RequiredArgsConstructor;

/**
 * 일정에 붙이려는 카테고리의 소유권을 확인한다. {@code domain:category}를 다른 도메인과 함께 아는
 * 곳은 {@code app:api}뿐이라 여기에 둔다.
 *
 * <p><b>포트가 둘인데 구현은 하나다.</b> 제안 수락 경로({@code domain:interpretation})와 직접 만드는
 * CRUD 경로({@code domain:schedule})가 같은 확인을 필요로 하는데, 두 도메인 모듈은 서로도
 * {@code domain:category}도 알지 못한다. 각자 자기 포트를 두고 여기서 하나로 받는다 — 확인이 두
 * 벌이 되면 한쪽만 고쳐지는 날이 온다.
 *
 * <p>없는 카테고리와 남의 카테고리를 구분하지 않고 둘 다 {@link CategoryNotFoundException}이다 —
 * 404로 존재 여부를 감추는 카테고리 API의 규칙을 그대로 따른다.
 */
@RequiredArgsConstructor
final class OwnedScheduleCategoryChecker implements ScheduleCategoryChecker, ScheduleCategoryOwnership {

    private final ScheduleCategoryRepository categories;

    @Override
    public void requireOwned(UUID userId, UUID categoryId) {
        if (categories.findByIdAndUserId(categoryId, userId).isEmpty()) {
            throw new CategoryNotFoundException(categoryId);
        }
    }
}
