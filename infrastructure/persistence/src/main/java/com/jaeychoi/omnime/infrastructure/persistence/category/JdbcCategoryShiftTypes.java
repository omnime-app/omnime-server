package com.jaeychoi.omnime.infrastructure.persistence.category;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.category.shift.CategoryShiftType;
import com.jaeychoi.omnime.domain.category.shift.CategoryShiftTypes;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 근무 종류의 근무 시간대({@code shift_types}의 개인 근무 줄, 재설계 4-1). 목록 통째 저장은 종류 행을 잠그고 한 트랜잭션에 줄마다 견주어
 * 고친다 — 같은 종류를 두 기기가 동시에 저장해도 둘이 섞여 6개를 넘지 않는다.
 *
 * <p>값(이름·약칭·시각·휴게·야간·색)이 바뀐 줄만 직전 값을 {@code shift_type_history}에 남기고 revision을 올린다. 차례만 바뀐 줄은 그대로다.
 * 빠진 줄은 지움 표시, 지운 줄의 id가 다시 오면 표시를 푼다. 약칭 유일은 살아 있는 줄끼리의 지연 검사라 맞바꾸기가 도중에 걸리지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcCategoryShiftTypes implements CategoryShiftTypes {

    private static final String COLUMNS =
            "SELECT id, category_id, name, code, start_time, end_time, break_minutes, night, color FROM shift_types";

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    @Override
    public List<CategoryShiftType> findByCategoryId(UUID categoryId) {
        return jdbc.query(
                COLUMNS + " WHERE category_id = :categoryId AND deleted_at IS NULL ORDER BY sort_order, created_at",
                new MapSqlParameterSource("categoryId", categoryId),
                (rs, i) -> row(rs));
    }

    @Override
    public Set<UUID> knownIds(UUID categoryId) {
        return Set.copyOf(jdbc.queryForList(
                "SELECT id FROM shift_types WHERE category_id = :categoryId",
                new MapSqlParameterSource("categoryId", categoryId),
                UUID.class));
    }

    @Override
    public Map<UUID, List<CategoryShiftType>> findByCategoryIds(Collection<UUID> categoryIds) {
        Map<UUID, List<CategoryShiftType>> byCategory = new LinkedHashMap<>();
        if (categoryIds.isEmpty()) {
            return byCategory;
        }
        jdbc.query(
                COLUMNS + " WHERE category_id IN (:categoryIds) AND deleted_at IS NULL"
                        + " ORDER BY category_id, sort_order, created_at",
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
            OffsetDateTime now = jdbc.queryForObject("SELECT now()", Map.of(), OffsetDateTime.class);
            Map<UUID, Stored> stored = new LinkedHashMap<>();
            jdbc.query(
                    "SELECT *, deleted_at IS NOT NULL AS deleted FROM shift_types WHERE category_id = :categoryId",
                    category,
                    rs -> {
                        stored.put(
                                rs.getObject("id", UUID.class),
                                new Stored(row(rs), rs.getInt("revision"), rs.getBoolean("deleted")));
                    });
            Set<UUID> kept = new HashSet<>();
            for (int order = 0; order < shiftTypes.size(); order++) {
                CategoryShiftType type = shiftTypes.get(order);
                kept.add(type.id());
                MapSqlParameterSource params = new MapSqlParameterSource("id", type.id())
                        .addValue("categoryId", categoryId)
                        .addValue("name", type.name())
                        .addValue("code", type.code())
                        .addValue("start", type.start())
                        .addValue("end", type.end())
                        .addValue("breakMinutes", type.breakMinutes())
                        .addValue("night", type.night())
                        .addValue("color", type.color())
                        .addValue("sortOrder", order)
                        .addValue("now", now);
                Stored before = stored.get(type.id());
                if (before == null) {
                    jdbc.update(
                            """
                            INSERT INTO shift_types
                                (id, category_id, name, code, start_time, end_time, break_minutes, night, color, sort_order,
                                 revision, created_at, updated_at)
                            VALUES (:id, :categoryId, :name, :code, :start, :end, :breakMinutes, :night, :color, :sortOrder,
                                    1, :now, :now)
                            """,
                            params);
                    continue;
                }
                boolean changed = !sameValues(before.type(), type);
                if (changed) {
                    keepHistory(type.id(), before.revision(), now);
                }
                jdbc.update(
                        """
                        UPDATE shift_types
                           SET name = :name, code = :code, start_time = :start, end_time = :end,
                               break_minutes = :breakMinutes, night = :night, color = :color, sort_order = :sortOrder,
                               revision = revision + :bump, deleted_at = NULL, updated_at = :now
                         WHERE id = :id AND category_id = :categoryId
                        """,
                        params.addValue("bump", changed ? 1 : 0));
            }
            List<UUID> gone = stored.entrySet().stream()
                    .filter(entry -> !entry.getValue().deleted() && !kept.contains(entry.getKey()))
                    .map(Map.Entry::getKey)
                    .toList();
            if (!gone.isEmpty()) {
                jdbc.update(
                        "UPDATE shift_types SET deleted_at = :now, updated_at = :now WHERE id IN (:gone)",
                        new MapSqlParameterSource("gone", gone).addValue("now", now));
            }
            return findByCategoryId(categoryId);
        });
    }

    /** 바뀌기 직전 값을 이력으로 — 그 revision이 시작된 때(앞 revision이 끝난 때, 처음이면 만든 때)부터 지금까지 그 값이었다. */
    private void keepHistory(UUID shiftTypeId, int revision, OffsetDateTime now) {
        jdbc.update(
                """
                INSERT INTO shift_type_history
                    (shift_type_id, revision, name, code, start_time, end_time, break_minutes, night, color, valid_from, valid_to)
                SELECT t.id, t.revision, t.name, t.code, t.start_time, t.end_time, t.break_minutes, t.night, t.color,
                       COALESCE((SELECT h.valid_to FROM shift_type_history h
                                  WHERE h.shift_type_id = t.id AND h.revision = t.revision - 1), t.created_at),
                       :now
                  FROM shift_types t
                 WHERE t.id = :id AND t.revision = :revision
                """,
                new MapSqlParameterSource("id", shiftTypeId)
                        .addValue("revision", revision)
                        .addValue("now", now));
    }

    private static boolean sameValues(CategoryShiftType a, CategoryShiftType b) {
        return a.name().equals(b.name())
                && a.code().equals(b.code())
                && a.start().equals(b.start())
                && a.end().equals(b.end())
                && a.breakMinutes() == b.breakMinutes()
                && a.night() == b.night()
                && Objects.equals(a.color(), b.color());
    }

    private record Stored(CategoryShiftType type, int revision, boolean deleted) {}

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
