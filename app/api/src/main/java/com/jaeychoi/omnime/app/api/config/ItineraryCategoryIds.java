package com.jaeychoi.omnime.app.api.config;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;

import lombok.RequiredArgsConstructor;

/**
 * 여정 성격의 종류. {@code domain:schedule}과 {@code domain:category}를 함께 아는 곳은 {@code app:api}뿐이라
 * 여기에 둔다 — {@link TodoCategoryIds}와 같은 꼴이다.
 */
@RequiredArgsConstructor
final class ItineraryCategoryIds implements ItineraryCategories {

    private final ScheduleCategoryRepository categories;

    @Override
    public Set<UUID> idsFor(UUID userId) {
        return categories.findAllByUserId(userId).stream()
                .filter(category -> category.type() == CategoryType.ITINERARY)
                .map(ScheduleCategory::id)
                .collect(Collectors.toSet());
    }
}
