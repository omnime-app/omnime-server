package com.jaeychoi.omnime.infrastructure.persistence.theme;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.theme.ColorTheme;
import com.jaeychoi.omnime.domain.theme.ThemeColors;
import com.jaeychoi.omnime.domain.theme.manage.ColorThemeStore;
import com.jaeychoi.omnime.domain.theme.manage.ManagedColorTheme;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class JdbcColorThemeStore implements ColorThemeStore {

    private static final String COLUMNS = "background, surface, fill, text_primary, text_secondary, text_tertiary,"
            + " border, accent, accent_pressed, on_accent, holiday, saturday";

    private final JdbcTemplate jdbc;

    @Override
    public List<ManagedColorTheme> findAll() {
        return jdbc.query(
                "SELECT id, name, brightness, tier, sort_order, published, " + COLUMNS
                        + " FROM color_themes ORDER BY sort_order, id",
                (rs, row) -> new ManagedColorTheme(ColorThemeRows.theme(rs), rs.getBoolean("published")));
    }

    @Override
    public boolean insert(ManagedColorTheme managed) {
        ColorTheme theme = managed.theme();
        ThemeColors c = theme.colors();
        return jdbc.update(
                        "INSERT INTO color_themes (id, name, brightness, tier, sort_order, published, " + COLUMNS
                                + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                                + " ON CONFLICT (id) DO NOTHING",
                        theme.id(),
                        theme.name(),
                        theme.brightness().name(),
                        theme.tier().name(),
                        theme.sortOrder(),
                        managed.published(),
                        c.background(),
                        c.surface(),
                        c.fill(),
                        c.textPrimary(),
                        c.textSecondary(),
                        c.textTertiary(),
                        c.border(),
                        c.accent(),
                        c.accentPressed(),
                        c.onAccent(),
                        c.holiday(),
                        c.saturday())
                == 1;
    }

    @Override
    public boolean update(ManagedColorTheme managed) {
        ColorTheme theme = managed.theme();
        ThemeColors c = theme.colors();
        return jdbc.update(
                        """
                        UPDATE color_themes
                           SET name = ?, brightness = ?, tier = ?, sort_order = ?, published = ?,
                               background = ?, surface = ?, fill = ?, text_primary = ?, text_secondary = ?,
                               text_tertiary = ?, border = ?, accent = ?, accent_pressed = ?, on_accent = ?,
                               holiday = ?, saturday = ?, updated_at = now()
                         WHERE id = ?
                        """,
                        theme.name(),
                        theme.brightness().name(),
                        theme.tier().name(),
                        theme.sortOrder(),
                        managed.published(),
                        c.background(),
                        c.surface(),
                        c.fill(),
                        c.textPrimary(),
                        c.textSecondary(),
                        c.textTertiary(),
                        c.border(),
                        c.accent(),
                        c.accentPressed(),
                        c.onAccent(),
                        c.holiday(),
                        c.saturday(),
                        theme.id())
                == 1;
    }
}
