package com.jaeychoi.omnime.app.api.config;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.shift.CategoryShiftType;
import com.jaeychoi.omnime.domain.category.shift.CategoryShiftTypes;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftCategory;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeRef;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;

import lombok.RequiredArgsConstructor;

/**
 * 근무 종류와 그 시간대를 일정 쪽에 옮겨 준다. {@code domain:schedule}과 {@code domain:category}를 함께 아는 곳은 {@code app:api}뿐이라
 * 여기에 둔다 — {@link ItineraryCategoryIds}와 같은 꼴이다.
 */
@RequiredArgsConstructor
final class ShiftCategoryLookup implements ShiftTypes {

    private final ScheduleCategoryRepository categories;
    private final CategoryShiftTypes shiftTypes;

    @Override
    public Set<UUID> shiftCategoryIds(UUID userId) {
        return categories.findAllByUserId(userId).stream()
                .filter(category -> category.type() == CategoryType.SHIFT)
                .map(ScheduleCategory::id)
                .collect(Collectors.toSet());
    }

    @Override
    public Optional<ShiftCategory> shiftCategory(UUID userId, UUID categoryId) {
        return categories
                .findByIdAndUserId(categoryId, userId)
                .filter(category -> category.type() == CategoryType.SHIFT)
                .map(category -> new ShiftCategory(
                        category.id(),
                        category.name(),
                        shiftTypes.findByCategoryId(category.id()).stream()
                                .map(ShiftCategoryLookup::ref)
                                .toList()));
    }

    private static ShiftTypeRef ref(CategoryShiftType type) {
        return new ShiftTypeRef(
                type.id(), type.name(), type.code(), type.start(), type.end(), type.breakMinutes(), type.color());
    }
}
