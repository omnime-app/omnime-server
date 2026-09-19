package com.jaeychoi.omnime.infrastructure.persistence.theme;

import java.sql.ResultSet;
import java.sql.SQLException;

import com.jaeychoi.omnime.domain.theme.ColorTheme;
import com.jaeychoi.omnime.domain.theme.ThemeBrightness;
import com.jaeychoi.omnime.domain.theme.ThemeColors;
import com.jaeychoi.omnime.domain.theme.ThemeTier;

/** {@code color_themes}의 한 행을 테마로. 앱이 읽는 쪽과 관리 콘솔이 읽는 쪽이 같은 모양으로 읽어야 한다. */
final class ColorThemeRows {

    static ColorTheme theme(ResultSet rs) throws SQLException {
        return new ColorTheme(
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
                        rs.getString("saturday")));
    }

    private ColorThemeRows() {}
}
