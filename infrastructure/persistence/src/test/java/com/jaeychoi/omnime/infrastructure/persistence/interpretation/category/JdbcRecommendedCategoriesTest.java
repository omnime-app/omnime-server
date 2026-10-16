package com.jaeychoi.omnime.infrastructure.persistence.interpretation.category;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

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

/** 적어 둔 추천 종류 — 처음 적은 것이 남고, 종류가 지워지면 비며(다시 고르지 않음), 제안이 지워지면 줄도 지워진다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcRecommendedCategoriesTest {

    private static final Instant NOW = Instant.parse("2026-10-16T12:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcRecommendedCategories recommended;
    private UUID user;

    @BeforeEach
    void setUp() {
        recommended = new JdbcRecommendedCategories(new NamedParameterJdbcTemplate(jdbc));
        user = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", user, "u-" + user);
    }

    @Test
    void keepsTheFirstRecommendation() {
        UUID proposal = proposal();
        UUID meeting = category("회의", 0);
        UUID promise = category("약속", 1);

        recommended.save(proposal, meeting, 0.9, "category-2026-10-16", NOW);
        recommended.save(proposal, promise, 0.99, "category-2026-10-16", NOW.plusSeconds(60));

        assertThat(recommended.categoryIdsOf(List.of(proposal))).containsEntry(proposal, meeting);
    }

    /** "맞는 것 없음"도 한 줄로 남는다 — 추천은 비고, 다시 묻지 않는다. */
    @Test
    void anEmptyRecommendationIsNotReturned() {
        UUID proposal = proposal();

        recommended.save(proposal, null, 0.4, "category-2026-10-16", NOW);

        assertThat(recommended.categoryIdsOf(List.of(proposal))).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM proposal_category_recommendations WHERE interpretation_id = ?",
                        Integer.class,
                        proposal))
                .isEqualTo(1);
    }

    @Test
    void aDeletedCategoryEmptiesTheRecommendation() {
        UUID proposal = proposal();
        UUID meeting = category("회의", 0);
        recommended.save(proposal, meeting, 0.9, "category-2026-10-16", NOW);

        jdbc.update("DELETE FROM schedule_categories WHERE id = ?", meeting);

        assertThat(recommended.categoryIdsOf(List.of(proposal))).isEmpty();
    }

    @Test
    void aDeletedProposalTakesItsRowAlong() {
        UUID proposal = proposal();
        recommended.save(proposal, category("회의", 0), 0.9, null, NOW);

        jdbc.update("DELETE FROM interpretations WHERE id = ?", proposal);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM proposal_category_recommendations WHERE interpretation_id = ?",
                        Integer.class,
                        proposal))
                .isZero();
    }

    private UUID proposal() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO interpretations (id, user_id, status, confidence) VALUES (?, ?, 'PENDING', 0.9)",
                id,
                user);
        return id;
    }

    private UUID category(String name, int order) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)"
                        + " VALUES (?, ?, ?, '#6366F2', ?, 'PLAIN')",
                id,
                user,
                name,
                order);
        return id;
    }
}
