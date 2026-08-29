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
}
