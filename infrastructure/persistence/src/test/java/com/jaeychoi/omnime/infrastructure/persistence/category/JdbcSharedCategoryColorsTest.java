package com.jaeychoi.omnime.infrastructure.persistence.category;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** "공유" 종류의 색을 실제 Postgres에 건다 — 바꾼 적 없으면 비어 있고, 다시 바꾸면 한 행을 고친다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcSharedCategoryColorsTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcSharedCategoryColors colors;
    private UUID userId;

    @BeforeEach
    void setUp() {
        colors = new JdbcSharedCategoryColors(new NamedParameterJdbcTemplate(jdbc));
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "민수-" + userId);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    void isEmptyUntilChangedThenKeepsOneRowPerPerson() {
        assertThat(colors.colorOf(userId)).isEmpty();

        colors.save(userId, "#E64545");
        colors.save(userId, "#21B273");

        assertThat(colors.colorOf(userId)).contains("#21B273");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shared_category_colors WHERE user_id = ?", Integer.class, userId))
                .isEqualTo(1);
    }

    @Test
    void goesAwayWithThePerson() {
        colors.save(userId, "#E64545");

        jdbc.update("DELETE FROM users WHERE id = ?", userId);

        assertThat(colors.colorOf(userId)).isEmpty();
    }
}
