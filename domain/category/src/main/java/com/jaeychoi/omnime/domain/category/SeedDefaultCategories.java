package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

/**
 * 가입 직후 기본 카테고리 4개(회의/마감/할 일/개인)를 만든다.
 *
 * <p>{@code domain:user}가 이 클래스를 직접 부르지 않는다 — 도메인 모듈끼리는 의존하지 않는다.
 * {@code app:api}가 {@code UserProvisioner} 포트를 이 유스케이스에 위임해 엮는다.
 */
public class SeedDefaultCategories {

    private final ScheduleCategoryRepository categories;

    public SeedDefaultCategories(ScheduleCategoryRepository categories) {
        this.categories = categories;
    }

    public void seed(UUID userId) {
        int sortOrder = 0;
        for (BuiltInCategory builtIn : BuiltInCategory.values()) {
            categories.save(ScheduleCategory.createBuiltIn(userId, builtIn, sortOrder++));
        }
    }
}
