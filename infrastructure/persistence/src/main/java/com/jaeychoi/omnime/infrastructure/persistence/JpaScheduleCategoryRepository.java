package com.jaeychoi.omnime.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.BuiltInCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;

final class JpaScheduleCategoryRepository implements ScheduleCategoryRepository {

    private final ScheduleCategoryJpaRepository categories;

    JpaScheduleCategoryRepository(ScheduleCategoryJpaRepository categories) {
        this.categories = categories;
    }

    @Override
    public List<ScheduleCategory> findAllByUserId(UUID userId) {
        return categories.findByUserIdOrderBySortOrderAscCreatedAtAsc(userId).stream()
                .map(ScheduleCategoryEntity::toDomain)
                .toList();
    }

    @Override
    public Optional<ScheduleCategory> findByIdAndUserId(UUID id, UUID userId) {
        return categories.findByIdAndUserId(id, userId).map(ScheduleCategoryEntity::toDomain);
    }

    @Override
    public Optional<ScheduleCategory> findByUserIdAndBuiltInKey(UUID userId, BuiltInCategory builtInKey) {
        return categories.findByUserIdAndBuiltInKey(userId, builtInKey.name()).map(ScheduleCategoryEntity::toDomain);
    }

    @Override
    public boolean existsByUserIdAndName(UUID userId, String name) {
        return categories.existsByUserIdAndName(userId, name);
    }

    @Override
    public long countByUserId(UUID userId) {
        return categories.countByUserId(userId);
    }

    @Override
    public ScheduleCategory save(ScheduleCategory category) {
        // 신규 생성이면 지금 시각을, 수정이면 기존 created_at을 그대로 쓴다. sortOrder는
        // (sortOrder, createdAt) 정렬의 타이브레이커라 수정 시 흔들리면 안 된다.
        OffsetDateTime createdAt = categories
                .findById(category.id())
                .map(ScheduleCategoryEntity::createdAt)
                .orElseGet(OffsetDateTime::now);
        ScheduleCategoryEntity saved = categories.saveAndFlush(ScheduleCategoryEntity.from(category, createdAt));
        return saved.toDomain();
    }

    @Override
    public void deleteById(UUID id) {
        categories.deleteById(id);
    }

    /**
     * {@code schedules.category_id} 컬럼이 아직 없어(다른 작업에서 추가 예정) 지금은 옮길 일정이 없다.
     * 컬럼이 생기면 여기서 실제 UPDATE를 실행하고, {@link #deleteById(UUID)}와 함께 하나의
     * {@code TransactionTemplate} 블록으로 묶는다({@code JpaScheduleRepository.save} 참고).
     */
    @Override
    public void reassignSchedules(UUID categoryId, UUID reassignToCategoryId) {
        // 의도적으로 비워둔다.
    }
}
