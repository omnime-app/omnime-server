package com.jaeychoi.omnime.infrastructure.persistence.theme;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.theme.ColorTheme;
import com.jaeychoi.omnime.domain.theme.ColorThemeRepository;
import com.jaeychoi.omnime.domain.theme.ThemeBrightness;
import com.jaeychoi.omnime.domain.theme.ThemeColors;
import com.jaeychoi.omnime.domain.theme.ThemeTier;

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
                (rs, row) -> new ColorTheme(
                        rs.getString("id"),
                        rs.getString("name"),
                        ThemeBrightness.valueOf(rs.getString("brightness")),
                        ThemeTier.valueOf(rs.getString("tier")),
                        rs.getInt("sort_order"),
                        new ThemeColors(
                                rs.getString("background"),
                                rs.getString("surface"),
                                rs.getString("fill"),
                                rs.getString("text_primary"),
                                rs.getString("text_secondary"),
                                rs.getString("text_tertiary"),
                                rs.getString("border"),
                                rs.getString("accent"),
                                rs.getString("accent_pressed"),
                                rs.getString("on_accent"),
                                rs.getString("holiday"),
                                rs.getString("saturday"))));
    }
}
