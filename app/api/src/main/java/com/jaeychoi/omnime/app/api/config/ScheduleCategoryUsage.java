package com.jaeychoi.omnime.app.api.config;

import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryUsage;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 카테고리별 일정 수를 일정 쪽에서 센다. {@code domain:category}와 {@code domain:schedule}을 함께 아는
 * 곳은 {@code app:api}뿐이라 여기에 둔다 — {@link OwnedScheduleCategoryChecker}와 같은 꼴이다.
 */
@RequiredArgsConstructor
final class ScheduleCategoryUsage implements CategoryUsage {

    private final ScheduleRepository schedules;

    @Override
    public Map<UUID, Long> countsByCategoryId(UUID userId) {
        return schedules.countActiveByCategoryId(userId);
    }
}
