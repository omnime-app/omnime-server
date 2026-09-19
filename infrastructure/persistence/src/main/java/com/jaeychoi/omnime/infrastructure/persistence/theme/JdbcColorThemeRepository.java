package com.jaeychoi.omnime.infrastructure.persistence.theme;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.theme.ColorTheme;
import com.jaeychoi.omnime.domain.theme.ColorThemeRepository;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class JdbcColorThemeRepository implements ColorThemeRepository {

    private final JdbcTemplate jdbc;

    @Override
    public List<ColorTheme> findPublished() {
        return jdbc.query(
                """
                SELECT id, name, brightness, tier, sort_order,
                       background, surface, fill, text_primary, text_secondary, text_tertiary, border,
                       accent, accent_pressed, on_accent, holiday, saturday
                  FROM color_themes
                 WHERE published
                 ORDER BY sort_order, id
                """,
                (rs, row) -> ColorThemeRows.theme(rs));
    }
}
