package com.jaeychoi.omnime.domain.category.shift;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 근무 시간대 표의 메모리 대역. 목록 통째 저장은 그 종류의 목록을 갈아 끼운다(차례 그대로). */
public class InMemoryCategoryShiftTypes implements CategoryShiftTypes {

    private final Map<UUID, List<CategoryShiftType>> byCategory = new HashMap<>();

    @Override
    public List<CategoryShiftType> findByCategoryId(UUID categoryId) {
        return List.copyOf(byCategory.getOrDefault(categoryId, List.of()));
    }

    @Override
    public Map<UUID, List<CategoryShiftType>> findByCategoryIds(Collection<UUID> categoryIds) {
        Map<UUID, List<CategoryShiftType>> found = new LinkedHashMap<>();
        for (UUID categoryId : categoryIds) {
            List<CategoryShiftType> types = byCategory.get(categoryId);
            if (types != null && !types.isEmpty()) {
                found.put(categoryId, List.copyOf(types));
            }
        }
        return found;
    }

    @Override
    public List<CategoryShiftType> replace(UUID categoryId, List<CategoryShiftType> shiftTypes) {
        byCategory.put(categoryId, new ArrayList<>(shiftTypes));
        return findByCategoryId(categoryId);
    }
}
