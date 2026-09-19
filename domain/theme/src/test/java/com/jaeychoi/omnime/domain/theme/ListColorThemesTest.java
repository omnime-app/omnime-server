package com.jaeychoi.omnime.domain.theme;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class ListColorThemesTest {

    private final List<ColorTheme> stored = new ArrayList<>();
    private final ListColorThemes list = new ListColorThemes(() -> List.copyOf(stored));

    /** 앱은 version이 같으면 목록을 다시 받지 않는다. 내용이 같으면 늘 같은 값이어야 한다. */
    @Test
    void versionIsStableForTheSameContent() {
        stored.add(ThemeFixtures.theme("latte", 10, ThemeFixtures.readableLight()));

        assertThat(list.list().version()).isEqualTo(list.list().version());
    }

    /** 사람이 번호를 올리지 않아도 테마를 더하거나 색 하나를 고치면 앱이 새 목록을 받는다. */
    @Test
    void versionChangesWhenAThemeIsAddedOrRecolored() {
        stored.add(ThemeFixtures.theme("latte", 10, ThemeFixtures.readableLight()));
        String first = list.list().version();

        stored.add(ThemeFixtures.theme("mint", 20, ThemeFixtures.readableLight()));
        String added = list.list().version();

        stored.set(1, ThemeFixtures.theme("mint", 20, withHoliday("#B8453A")));
        String recolored = list.list().version();

        assertThat(added).isNotEqualTo(first);
        assertThat(recolored).isNotEqualTo(added);
    }

    /** 대비가 모자란 테마 하나 때문에 앱 화면이 읽히지 않게 되지 않도록, 내보내기 전에 거른다. */
    @Test
    void unreadableThemesAreLeftOut() {
        stored.add(ThemeFixtures.theme("latte", 10, ThemeFixtures.readableLight()));
        stored.add(ThemeFixtures.theme(
                "fog",
                20,
                new ThemeColors(
                        "#F4F4F4", "#FFFFFF", "#EAEAEA", "#D0D0D0", "#DDDDDD", "#E5E5E5", "#EEEEEE", "#E0E0E0",
                        "#D0D0D0", "#FFFFFF", "#F0B0B0", "#B0C0F0")));

        assertThat(list.list().themes()).extracting(ColorTheme::id).containsExactly("latte");
    }

    private static ThemeColors withHoliday(String holiday) {
        ThemeColors base = ThemeFixtures.readableLight();
        return new ThemeColors(
                base.background(),
                base.surface(),
                base.fill(),
                base.textPrimary(),
                base.textSecondary(),
                base.textTertiary(),
                base.border(),
                base.accent(),
                base.accentPressed(),
                base.onAccent(),
                holiday,
                base.saturday());
    }
}
