package com.jaeychoi.omnime.domain.category;

import java.util.List;
import java.util.UUID;

public class ListCategories {

    private final ScheduleCategoryRepository categories;

    public ListCategories(ScheduleCategoryRepository categories) {
        this.categories = categories;
    }

    public List<ScheduleCategory> list(UUID userId) {
        return categories.findAllByUserId(userId);
    }
}
