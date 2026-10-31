package com.jaeychoi.omnime.infrastructure.persistence.category;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.category.shift.CategoryShiftType;
import com.jaeychoi.omnime.domain.category.shift.CategoryShiftTypes;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 근무 종류의 근무 시간대({@code category_shift_types}). 목록 통째 저장은 종류 행을 잠그고 한 트랜잭션에 지우기·고치기·넣기를 한다
 * — 같은 종류를 두 기기가 동시에 저장해도 둘이 섞여 6개를 넘지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcCategoryShiftTypes implements CategoryShiftTypes {

    private static final String COLUMNS =
            "SELECT id, category_id, name, code, start_time, end_time, break_minutes, night, color FROM category_shift_types";

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    @Override
    public List<CategoryShiftType> findByCategoryId(UUID categoryId) {
        return jdbc.query(
                COLUMNS + " WHERE category_id = :categoryId ORDER BY sort_order, created_at",
                new MapSqlParameterSource("categoryId", categoryId),
                (rs, i) -> row(rs));
    }

    @Override
    public Map<UUID, List<CategoryShiftType>> findByCategoryIds(Collection<UUID> categoryIds) {
        Map<UUID, List<CategoryShiftType>> byCategory = new LinkedHashMap<>();
        if (categoryIds.isEmpty()) {
            return byCategory;
        }
        jdbc.query(
                COLUMNS + " WHERE category_id IN (:categoryIds) ORDER BY category_id, sort_order, created_at",
                new MapSqlParameterSource("categoryIds", categoryIds),
                rs -> {
                    byCategory
                            .computeIfAbsent(rs.getObject("category_id", UUID.class), key -> new ArrayList<>())
                            .add(row(rs));
                });
        return byCategory;
    }

    @Override
    public List<CategoryShiftType> replace(UUID categoryId, List<CategoryShiftType> shiftTypes) {
        return transactions.execute(status -> {
            MapSqlParameterSource category = new MapSqlParameterSource("categoryId", categoryId);
            jdbc.queryForList(
                    "SELECT id FROM schedule_categories WHERE id = :categoryId FOR UPDATE", category, UUID.class);
            List<UUID> kept = shiftTypes.stream().map(CategoryShiftType::id).toList();
            if (kept.isEmpty()) {
                jdbc.update("DELETE FROM category_shift_types WHERE category_id = :categoryId", category);
            } else {
                jdbc.update(
                        "DELETE FROM category_shift_types WHERE category_id = :categoryId AND id NOT IN (:kept)",
                        new MapSqlParameterSource("categoryId", categoryId).addValue("kept", kept));
            }
            for (int order = 0; order < shiftTypes.size(); order++) {
                CategoryShiftType type = shiftTypes.get(order);
                MapSqlParameterSource params = new MapSqlParameterSource("id", type.id())
                        .addValue("categoryId", categoryId)
                        .addValue("name", type.name())
                        .addValue("code", type.code())
                        .addValue("start", type.start())
                        .addValue("end", type.end())
                        .addValue("breakMinutes", type.breakMinutes())
                        .addValue("night", type.night())
                        .addValue("color", type.color())
                        .addValue("sortOrder", order);
                int updated = jdbc.update(
                        """
                        UPDATE category_shift_types
                           SET name = :name, code = :code, start_time = :start, end_time = :end,
                               break_minutes = :breakMinutes, night = :night, color = :color, sort_order = :sortOrder,
                               updated_at = NOW()
                         WHERE id = :id AND category_id = :categoryId
                        """,
                        params);
                if (updated == 0) {
                    jdbc.update(
                            """
                            INSERT INTO category_shift_types
                                (id, category_id, name, code, start_time, end_time, break_minutes, night, color, sort_order)
                            VALUES (:id, :categoryId, :name, :code, :start, :end, :breakMinutes, :night, :color, :sortOrder)
                            """,
                            params);
                }
            }
            return findByCategoryId(categoryId);
        });
    }

    private static CategoryShiftType row(ResultSet rs) throws SQLException {
        return new CategoryShiftType(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("code"),
                rs.getObject("start_time", LocalTime.class),
                rs.getObject("end_time", LocalTime.class),
                rs.getInt("break_minutes"),
                rs.getBoolean("night"),
                rs.getString("color"));
    }
}
