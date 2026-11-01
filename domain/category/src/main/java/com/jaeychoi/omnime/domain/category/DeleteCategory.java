package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class DeleteCategory {

    private final ScheduleCategoryRepository categories;

    /**
     * 카테고리를 지운다. 가입 시드가 만든 카테고리도 사용자 소유라 예외가 아니다.
     *
     * <p>그 카테고리를 쓰던 일정은 무카테고리가 된다 — 저장소가 지운 일정까지 종류를 비우고 근무·기념일 곁 줄을 정리한 뒤 지운다(재설계 PR-E: DB가
     * 몰래 비우지 않는다). 다른 카테고리로 옮기지 않는다 — 사용자가 지운 분류를 서버가 대신 골라주지 않는다.
     */
    public void delete(UUID userId, UUID categoryId) {
        ScheduleCategory category = categories
                .findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        categories.deleteById(category.id());
    }
}
