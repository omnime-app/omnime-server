package com.jaeychoi.omnime.domain.category.shift;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;

import lombok.RequiredArgsConstructor;

/**
 * 근무 종류의 근무 시간대. <b>성격이 근무일 때만 보인다</b> — 근무에서 다른 성격으로 바꾼 종류는 행이 남아 있어도 빈 목록이고, 다시
 * 근무로 바꾸면 그대로 돌아온다(화면 기획 4-4).
 */
@RequiredArgsConstructor
public class ListCategoryShiftTypes {

    private final ScheduleCategoryRepository categories;
    private final CategoryShiftTypes shiftTypes;

    /** 내 종류가 아니면 {@link CategoryNotFoundException}. 근무가 아닌 종류는 빈 목록이다. */
    public List<CategoryShiftType> list(UUID userId, UUID categoryId) {
        ScheduleCategory category = categories
                .findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));
        return category.type() == CategoryType.SHIFT ? shiftTypes.findByCategoryId(categoryId) : List.of();
    }

    /** 종류 목록 한 화면의 시간대 — 근무 종류만 한 번에 읽는다. 근무가 아니거나 시간대가 없는 종류는 빠진다. */
    public Map<UUID, List<CategoryShiftType>> of(Collection<ScheduleCategory> listed) {
        List<UUID> shiftCategories = listed.stream()
                .filter(category -> category.type() == CategoryType.SHIFT)
                .map(ScheduleCategory::id)
                .toList();
        return shiftCategories.isEmpty() ? Map.of() : shiftTypes.findByCategoryIds(shiftCategories);
    }
}
