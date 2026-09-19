package com.jaeychoi.omnime.infrastructure.persistence.theme;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.theme.ColorTheme;
import com.jaeychoi.omnime.domain.theme.ThemeContrast;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 마이그레이션이 심은 테마를 실제 스키마에서 읽는다. 심은 값이 앱에 들어 있는 테마와 같아야 하고, 모두 대비
 * 기준을 넘어야 한다 — 하나라도 넘지 못하면 목록에서 조용히 빠져 앱과 서버의 테마 수가 어긋난다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ColorThemeRepositoryBoundaryTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcColorThemeRepository themes;

    @BeforeEach
    void setUp() {
        themes = new JdbcColorThemeRepository(jdbc);
    }

    @Test
    void seededThemesMatchTheAppInOrder() {
        List<ColorTheme> published = themes.findPublished();

        assertThat(published)
                .extracting(ColorTheme::id)
                .containsExactly(
                        "latte",
                        "sakura",
                        "lavender",
                        "mint",
                        "clay",
                        "paper",
                        "sky",
                        "butter",
                        "midnight",
                        "forest",
                        "espresso",
                        "dusk",
                        "slate",
                        "wine",
                        "black");
    }

    @Test
    void everySeededThemeIsReadable() {
        assertThat(themes.findPublished()).allSatisfy(theme -> assertThat(ThemeContrast.problems(theme.colors()))
                .as(theme.id())
                .isEmpty());
    }

    /** 내리고 싶은 테마는 지우지 않고 published를 끈다. 고른 사람의 설정이 그 이름을 가리킨다. */
    @Test
    void unpublishedThemesAreLeftOut() {
        jdbc.update("UPDATE color_themes SET published = FALSE WHERE id = 'wine'");

        assertThat(themes.findPublished()).extracting(ColorTheme::id).doesNotContain("wine");
    }
}
