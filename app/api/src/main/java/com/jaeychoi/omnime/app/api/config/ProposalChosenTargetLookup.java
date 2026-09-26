package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ChosenTargetLookup;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 사용자가 직접 고른 일정이 대상이 될 수 있는지를 일정·카테고리에서 읽는다. {@code domain:interpretation}이 둘을
 * 몰라도 되게 여기서 엮는다.
 *
 * <p><b>한 번에 읽는다.</b> 고른 일정은 소유자 조건을 건 조회 하나로, 할 일 카테고리는 사용자 카테고리 목록 하나로
 * 끝난다. 남의 일정은 조회에서 빠지므로 결과에 없다 — 없는 일정과 구별하지 않는다.
 */
@RequiredArgsConstructor
final class ProposalChosenTargetLookup implements ChosenTargetLookup {

    private final ScheduleRepository schedules;
    private final ScheduleCategoryRepository categories;

    @Override
    public Map<UUID, ChosenTarget> findAll(UUID userId, Collection<UUID> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return Map.of();
        }
        Set<UUID> todoCategories = categories.findAllByUserId(userId).stream()
                .filter(category -> category.type() == CategoryType.TODO)
                .map(ScheduleCategory::id)
                .collect(Collectors.toSet());
        return schedules.findAllByIdInAndUserId(scheduleIds, userId).stream()
                .collect(Collectors.toMap(
                        Schedule::id,
                        schedule -> new ChosenTarget(
                                !schedule.isReadOnly(),
                                schedule.categoryId() != null && todoCategories.contains(schedule.categoryId()))));
    }
}
