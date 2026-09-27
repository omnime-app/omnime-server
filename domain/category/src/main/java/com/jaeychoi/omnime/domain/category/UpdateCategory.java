package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 이름·색 수정. 가입 시드가 만든 카테고리도 사용자 소유라 같은 규칙으로 바꿀 수 있다. */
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

        return categories.save(current.applying(typeGuarded(current, update)));
    }

    /**
     * <b>여정 종류의 성격은 이 길로 바뀌지 않는다.</b> 옛 앱은 여정을 모르는 값이라 기본으로 읽고, 이름·색만
     * 고쳐도 {@code type: PLAIN}을 함께 보낸다 — 그대로 받으면 여정이 소리 없이 기본이 되고 코스가
     * 사라진 것처럼 보인다. 성격을 바꾸는 길은 확인 창을 거치는 {@link ChangeCategoryType} 하나다.
     *
     * <p>여정만 막는 것은 다른 성격은 옛 앱도 알아서 덮어쓸 일이 없기 때문이다. 성격이 또 생기면 여기에 더한다.
     */
    private static CategoryUpdate typeGuarded(ScheduleCategory current, CategoryUpdate update) {
        return current.type() == CategoryType.ITINERARY ? update.keepingType() : update;
    }
}
