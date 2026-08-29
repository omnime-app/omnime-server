package com.jaeychoi.omnime.domain.category;

import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class ListCategories {

    private final ScheduleCategoryRepository categories;

    public List<ScheduleCategory> list(UUID userId) {
        return categories.findAllByUserId(userId);
    }
}
