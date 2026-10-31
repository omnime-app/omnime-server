package com.jaeychoi.omnime.domain.theme.manage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.theme.ColorTheme;
import com.jaeychoi.omnime.domain.theme.ThemeBrightness;
import com.jaeychoi.omnime.domain.theme.ThemeColors;
import com.jaeychoi.omnime.domain.theme.ThemeTier;

class ManageColorThemesTest {

    private static final UUID ADMIN = UUID.randomUUID();

    private final Map<String, ManagedColorTheme> stored = new LinkedHashMap<>();
    private final List<String> log = new ArrayList<>();
    private final ManageColorThemes manage = new ManageColorThemes(
            new ColorThemeStore() {
                @Override
                public List<ManagedColorTheme> findAll() {
                    return List.copyOf(stored.values());
                }

                @Override
                public boolean insert(ManagedColorTheme theme) {
                    return stored.putIfAbsent(theme.theme().id(), theme) == null;
                }

                @Override
                public boolean update(ManagedColorTheme theme) {
                    return stored.replace(theme.theme().id(), theme) != null;
                }
            },
            new ColorThemeChangeLog() {
                @Override
                public void created(UUID adminId, String themeId, String ip) {
                    log.add("created " + themeId);
                }

                @Override
                public void edited(UUID adminId, String themeId, String ip) {
                    log.add("edited " + themeId);
                }
            });

    @Test
    void createsAndRecords() {
        manage.create(ADMIN, theme("ocean", readable()), "127.0.0.1");

        assertThat(manage.list()).extracting(managed -> managed.theme().id()).containsExactly("ocean");
        assertThat(log).containsExactly("created ocean");
    }

    /** 저장할 때 막아야 만든 사람이 안다. 내보낼 때만 거르면 테마가 조용히 앱에서 빠진다. */
    @Test
    void refusesAnUnreadableThemeAndSaysWhy() {
        assertThatThrownBy(() -> manage.create(ADMIN, theme("fog", faintText()), "127.0.0.1"))
                .isInstanceOfSatisfying(UnreadableColorThemeException.class, e -> assertThat(e.problems())
                        .anyMatch(problem -> problem.startsWith("본문 글자")));
        assertThat(stored).isEmpty();
        assertThat(log).isEmpty();
    }

    @Test
    void refusesADuplicateName() {
        manage.create(ADMIN, theme("ocean", readable()), "127.0.0.1");

        assertThatThrownBy(() -> manage.create(ADMIN, theme("ocean", readable()), "127.0.0.1"))
                .isInstanceOf(ColorThemeAlreadyExistsException.class);
    }

    @Test
    void editsOnlyAnExistingThemeAndRecords() {
        assertThatThrownBy(() -> manage.edit(ADMIN, theme("ocean", readable()), "127.0.0.1"))
                .isInstanceOf(ColorThemeNotFoundException.class);

        manage.create(ADMIN, theme("ocean", readable()), "127.0.0.1");
        manage.edit(ADMIN, new ManagedColorTheme(theme("ocean", readable()).theme(), false), "127.0.0.1");

        assertThat(stored.get("ocean").published()).isFalse();
        assertThat(log).containsExactly("created ocean", "edited ocean");
    }

    private static ManagedColorTheme theme(String id, ThemeColors colors) {
        return new ManagedColorTheme(
                new ColorTheme(id, id.toUpperCase(), ThemeBrightness.LIGHT, ThemeTier.FREE, 10, colors), true);
    }

    private static ThemeColors readable() {
        return new ThemeColors(
                "#F0F6FC", "#FFFFFF", "#DCE9F6", "#1F2E40", "#5E7188", "#93A5BA", "#D9E5F1", "#2F6FB5", "#245A95",
                "#FFFFFF", "#C04741", "#2F6FB5");
    }

    private static ThemeColors faintText() {
        return new ThemeColors(
                "#F0F6FC", "#FFFFFF", "#DCE9F6", "#C8D2DC", "#5E7188", "#93A5BA", "#D9E5F1", "#2F6FB5", "#245A95",
                "#FFFFFF", "#C04741", "#2F6FB5");
    }
}
