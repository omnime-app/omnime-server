package com.jaeychoi.omnime.infrastructure.persistence.category;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.BuiltInCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaScheduleCategoryRepository implements ScheduleCategoryRepository {

    private final ScheduleCategoryJpaRepository categories;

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
}
