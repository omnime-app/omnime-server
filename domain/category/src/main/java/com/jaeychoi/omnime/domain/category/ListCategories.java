package com.jaeychoi.omnime.domain.category;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class ListCategories {

    private final ScheduleCategoryRepository categories;
    private final CategoryUsage usage;

    /**
     * 카테고리를 정렬 순서대로, 각각 몇 건이 쓰고 있는지와 함께 돌려준다.
     *
     * <p>개수를 함께 주는 이유는 화면이 <b>무엇을 지울지</b> 정해야 하기 때문이다 — 한도에 막힌 사람에게
     * 0건인 카테고리가 지울 후보다. 세는 질의는 카테고리마다가 아니라 <b>한 번</b>이다.
     */
    public List<CategoryWithUsage> list(UUID userId) {
        Map<UUID, Long> counts = usage.countsByCategoryId(userId);
        return categories.findAllByUserId(userId).stream()
                .map(category -> new CategoryWithUsage(category, counts.getOrDefault(category.id(), 0L)))
                .toList();
    }
}
