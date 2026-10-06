package com.jaeychoi.omnime.app.api.config;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

import lombok.RequiredArgsConstructor;

/**
 * 여정 성격의 종류. {@code domain:schedule}과 {@code domain:category}를 함께 아는 곳은 {@code app:api}뿐이라
 * 여기에 둔다 — {@link TodoCategoryIds}와 같은 꼴이다.
 */
@RequiredArgsConstructor
final class ItineraryCategoryIds implements ItineraryCategories {

    private final ScheduleCategoryRepository categories;
    /** 모임 일정의 성격. 모임 일정에는 종류가 없어 성격이 일정에 적혀 있다. */
    private final TeamScheduleRecords teamRecords;

    /** 모임 일정을 모르는 조립(시험). */
    ItineraryCategoryIds(ScheduleCategoryRepository categories) {
        this(categories, TeamScheduleRecords.NONE);
    }

    @Override
    public boolean isTeamItinerary(UUID scheduleId) {
        return teamRecords
                .teamOf(scheduleId)
                .map(team -> team.categoryType() == TeamCategoryType.ITINERARY)
                .orElse(false);
    }

    @Override
    public Set<UUID> idsFor(UUID userId) {
        return categories.findAllByUserId(userId).stream()
                .filter(category -> category.type() == CategoryType.ITINERARY)
                .map(ScheduleCategory::id)
                .collect(Collectors.toSet());
    }
}
