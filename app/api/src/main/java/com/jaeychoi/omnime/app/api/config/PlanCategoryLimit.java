package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.ResolveUserPlan;
import com.jaeychoi.omnime.domain.category.CategoryLimit;

import lombok.RequiredArgsConstructor;

/**
 * 만들 수 있는 일정 종류 수를 요금제에서 읽는다.
 *
 * <p>요금제 판정은 {@link ResolveUserPlan} 한 곳을 지난다 — 여기서 따로 세면 "화면은 하나인데 저장은 다른
 * 수로 막는다"가 난다. {@link PlanCalendarImportCadence}와 같은 꼴이다.
 */
@RequiredArgsConstructor
public class PlanCategoryLimit implements CategoryLimit {

    private final ResolveUserPlan plans;

    @Override
    public int maxOwnCategoriesFor(UUID userId) {
        return plans.of(userId).limits().maxOwnCategories();
    }
}
