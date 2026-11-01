package com.jaeychoi.omnime.infrastructure.persistence.category;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.category.BuiltInCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaScheduleCategoryRepository implements ScheduleCategoryRepository {

    private final ScheduleCategoryJpaRepository categories;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;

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
    /**
     * 종류 행은 진짜로 지운다. 그 종류의 근무 시간대는 먼저 지움 표시를 하고 종류에서 뗀다 — 지난 근무가 계속 가리킨다(재설계 4-1).
     * 떼지 않으면 외래 키(CASCADE)가 함께 지운다(탈퇴 파기의 길).
     */
    public void deleteById(UUID id) {
        transactions.executeWithoutResult(status -> {
            jdbc.update(
                    """
                    UPDATE shift_types SET deleted_at = COALESCE(deleted_at, now()), category_id = NULL, updated_at = now()
                     WHERE category_id = :category
                    """,
                    new MapSqlParameterSource("category", id));
            categories.deleteById(id);
            categories.flush();
        });
    }
}
