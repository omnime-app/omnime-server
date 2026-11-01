package com.jaeychoi.omnime.infrastructure.persistence.category;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.category.BuiltInCategory;
import com.jaeychoi.omnime.domain.category.CategoryType;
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
        return transactions.execute(status -> {
            Optional<ScheduleCategory> before =
                    categories.findById(category.id()).map(ScheduleCategoryEntity::toDomain);
            OffsetDateTime createdAt = categories
                    .findById(category.id())
                    .map(ScheduleCategoryEntity::createdAt)
                    .orElseGet(OffsetDateTime::now);
            ScheduleCategoryEntity saved = categories.saveAndFlush(ScheduleCategoryEntity.from(category, createdAt));
            // 성격을 근무에서 다른 것으로 바꾸면 그 종류 일정(지운 것 포함)의 근무 줄을 지운다(설계 7절 ScheduleShape) — 근무가 아닌 일정에 근무 줄이
            // 남으면 근무 종료 알림·연장·근무 합계가 계속 근무로 센다. 일정이 든 종류는 다시 근무로 바꿀 수 없어 되돌릴 일이 없다.
            if (before.map(ScheduleCategory::type).orElse(null) == CategoryType.SHIFT
                    && category.type() != CategoryType.SHIFT) {
                dropShiftRowsOf(category.id());
            }
            // 기념일도 같다 — 성격이 기념일이 아니게 된 종류의 일정(지운 것 포함)에는 기념일 곁 줄을 두지 않는다.
            if (before.map(ScheduleCategory::type).orElse(null) == CategoryType.ANNIVERSARY
                    && category.type() != CategoryType.ANNIVERSARY) {
                dropAnniversaryRowsOf(category.id());
            }
            return saved.toDomain();
        });
    }

    /** 그 종류 일정(지운 것 포함)의 기념일 줄. 모임 일정은 종류가 없어 닿지 않는다. */
    private void dropAnniversaryRowsOf(UUID categoryId) {
        jdbc.update(
                """
                DELETE FROM schedule_anniversaries a USING schedules s
                 WHERE s.id = a.schedule_id AND s.category_id = :category
                """,
                new MapSqlParameterSource("category", categoryId));
    }

    /** 그 종류 일정(지운 것 포함)의 개인 근무 줄. 근무표 근무 줄은 종류가 없어 닿지 않는다. */
    private void dropShiftRowsOf(UUID categoryId) {
        jdbc.update(
                """
                DELETE FROM schedule_shifts f USING schedules s
                 WHERE s.id = f.schedule_id AND s.category_id = :category
                """,
                new MapSqlParameterSource("category", categoryId));
    }

    @Override
    /**
     * 종류 행은 진짜로 지운다. 그 종류 일정의 곁 줄(근무·기념일)을 먼저 지우고(종류 없는 일정은 근무도 기념일도 아니다), 시간대는 지움 표시를 하고
     * 종류에서 뗀다 — 다른 종류로 옮긴 근무가 아직 가리키면 남고, 아무도 가리키지 않으면 지운다(재설계 4-1·7절). 떼지 않으면 외래 키(CASCADE)가 함께
     * 지운다(탈퇴 파기의 길).
     *
     * <p><b>일정의 종류는 이 코드가 비운다</b>(재설계 PR-E 7절) — 살아 있는 일정·지운 일정의 종류와 함께하는 사람 줄의 종류를 한 문장에서. 외래 키는
     * 더는 SET NULL이 아니다: DB가 몰래 비우면 곁 줄이 남는다.
     */
    public void deleteById(UUID id) {
        transactions.executeWithoutResult(status -> {
            // 종류를 지우면 그 일정들은 종류 없는 일정이 된다 — 근무도 기념일도 아니므로 곁 줄을 먼저 지운다(설계 7절 ScheduleShape). 지운 일정도.
            dropShiftRowsOf(id);
            dropAnniversaryRowsOf(id);
            MapSqlParameterSource category = new MapSqlParameterSource("category", id);
            jdbc.update(
                    """
                    WITH cleared_schedules AS (
                        UPDATE schedules SET category_id = NULL WHERE category_id = :category RETURNING id)
                    UPDATE schedule_members SET category_id = NULL WHERE category_id = :category
                    """,
                    category);
            List<UUID> detached = jdbc.queryForList(
                    """
                    UPDATE shift_types SET deleted_at = COALESCE(deleted_at, now()), category_id = NULL, updated_at = now()
                     WHERE category_id = :category
                    RETURNING id
                    """,
                    category,
                    UUID.class);
            // 아무 근무도 가리키지 않게 된 시간대는 남길 까닭이 없다 — 소속이 없어 탈퇴 파기도 찾지 못한다(그 사람의 근무 줄로 찾는다).
            if (!detached.isEmpty()) {
                jdbc.update(
                        """
                        DELETE FROM shift_types t
                         WHERE t.id IN (:ids) AND NOT EXISTS (SELECT 1 FROM schedule_shifts f WHERE f.shift_type_id = t.id)
                        """,
                        new MapSqlParameterSource("ids", detached));
            }
            categories.deleteById(id);
            categories.flush();
        });
    }
}
