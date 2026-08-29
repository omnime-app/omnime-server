package com.jaeychoi.omnime.domain.category;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScheduleCategoryRepository {

    /** {@code sortOrder} 오름차순, 그다음 생성 순으로 반환한다. */
    List<ScheduleCategory> findAllByUserId(UUID userId);

    /** 소유자까지 함께 확인한다. 다른 사용자의 카테고리면 빈 값이다. */
    Optional<ScheduleCategory> findByIdAndUserId(UUID id, UUID userId);

    Optional<ScheduleCategory> findByUserIdAndBuiltInKey(UUID userId, BuiltInCategory builtInKey);

    boolean existsByUserIdAndName(UUID userId, String name);

    long countByUserId(UUID userId);

    ScheduleCategory save(ScheduleCategory category);

    /** 소유권 확인은 호출자 책임이다. 존재를 이미 확인한 id만 넘긴다. */
    void deleteById(UUID id);

    /**
     * {@code categoryId}가 쓰던 일정을 {@code reassignToCategoryId}로 옮긴다. 카테고리를 지우기 직전에
     * 호출되고, 옮기고 지우는 것은 한 트랜잭션으로 묶여야 한다.
     *
     * <p>{@code schedules.category_id} 컬럼이 아직 없어(다른 작업에서 추가 예정) 지금은 옮길 일정이
     * 없다. 컬럼이 생기면 어댑터 구현만 채운다.
     */
    void reassignSchedules(UUID categoryId, UUID reassignToCategoryId);
}
