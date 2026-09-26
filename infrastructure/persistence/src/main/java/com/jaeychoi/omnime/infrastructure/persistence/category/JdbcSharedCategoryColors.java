package com.jaeychoi.omnime.infrastructure.persistence.category;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.category.SharedCategoryColors;

import lombok.RequiredArgsConstructor;

/** "공유" 종류의 색. 사람마다 한 행이고, 바꾼 적이 없으면 행이 없다. */
@RequiredArgsConstructor
class JdbcSharedCategoryColors implements SharedCategoryColors {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Optional<String> colorOf(UUID userId) {
        return jdbc
                .queryForList(
                        "SELECT color FROM shared_category_colors WHERE user_id = :userId",
                        new MapSqlParameterSource("userId", userId),
                        String.class)
                .stream()
                .findFirst();
    }

    @Override
    public void save(UUID userId, String color) {
        jdbc.update(
                """
                INSERT INTO shared_category_colors (user_id, color, updated_at) VALUES (:userId, :color, NOW())
                ON CONFLICT (user_id) DO UPDATE SET color = EXCLUDED.color, updated_at = EXCLUDED.updated_at
                """,
                new MapSqlParameterSource("userId", userId).addValue("color", color));
    }
}
