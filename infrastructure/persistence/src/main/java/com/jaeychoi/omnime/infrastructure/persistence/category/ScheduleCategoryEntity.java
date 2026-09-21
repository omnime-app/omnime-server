package com.jaeychoi.omnime.infrastructure.persistence.category;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.category.BuiltInCategory;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;

@Entity
@Table(name = "schedule_categories")
class ScheduleCategoryEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String color;

    @Column(nullable = false)
    private String type;

    @Column(name = "built_in_key")
    private String builtInKey;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected ScheduleCategoryEntity() {}

    private ScheduleCategoryEntity(
            UUID id,
            UUID userId,
            String name,
            String color,
            String type,
            String builtInKey,
            int sortOrder,
            OffsetDateTime createdAt) {
        this.id = id;
        this.userId = userId;
        this.name = name;
        this.color = color;
        this.type = type;
        this.builtInKey = builtInKey;
        this.sortOrder = sortOrder;
        this.createdAt = createdAt;
    }

    /** {@code createdAt}은 이 어댑터가 관리한다 — 도메인 record는 그 값을 모른다. */
    static ScheduleCategoryEntity from(ScheduleCategory category, OffsetDateTime createdAt) {
        return new ScheduleCategoryEntity(
                category.id(),
                category.userId(),
                category.name(),
                category.color(),
                category.type().name(),
                category.builtInKey() != null ? category.builtInKey().name() : null,
                category.sortOrder(),
                createdAt);
    }

    ScheduleCategory toDomain() {
        return new ScheduleCategory(
                id,
                userId,
                name,
                color,
                CategoryType.valueOf(type),
                builtInKey != null ? BuiltInCategory.valueOf(builtInKey) : null,
                sortOrder);
    }

    OffsetDateTime createdAt() {
        return createdAt;
    }
}
