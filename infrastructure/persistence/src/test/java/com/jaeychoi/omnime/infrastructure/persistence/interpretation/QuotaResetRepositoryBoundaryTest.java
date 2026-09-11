package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 초기화 기록을 실제 스키마에 건다. "살아 있는 회원일 때만 쓴다"는 판정이 SQL 한 문장에 들어 있어
 * Postgres에서만 드러난다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class QuotaResetRepositoryBoundaryTest {

    private static final Instant FIRST = Instant.parse("2026-09-10T00:00:00Z");
    private static final Instant SECOND = Instant.parse("2026-09-15T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcQuotaResetRepository resets;
    private UUID adminId;

    @BeforeEach
    void setUp() {
        resets = new JdbcQuotaResetRepository(jdbc);
        adminId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', 'OPERATOR', 'ACTIVE')",
                adminId,
                "operator-" + adminId + "@omnime.test");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM interpretation_quota_resets");
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM admins");
    }

    @Test
    void readsTheLatestReset() {
        UUID userId = newUser();

        assertThat(resets.latestResetAt(userId)).isEmpty();

        assertThat(resets.record(userId, adminId, SECOND)).isTrue();
        assertThat(resets.record(userId, adminId, FIRST)).isTrue();

        assertThat(resets.latestResetAt(userId)).contains(SECOND);
    }

    @Test
    void refusesAWithdrawnMember() {
        UUID userId = newUser();
        jdbc.update("UPDATE users SET deleted_at = NOW() WHERE id = ?", userId);

        assertThat(resets.record(userId, adminId, FIRST)).isFalse();
        assertThat(resets.latestResetAt(userId)).isEmpty();
    }

    @Test
    void refusesAMemberWhoIsNotThere() {
        assertThat(resets.record(UUID.randomUUID(), adminId, FIRST)).isFalse();
    }

    @Test
    void goesAwayWithTheMember() {
        UUID userId = newUser();
        resets.record(userId, adminId, FIRST);

        jdbc.update("DELETE FROM users WHERE id = ?", userId);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM interpretation_quota_resets WHERE user_id = ?", Integer.class, userId))
                .isZero();
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "reset-" + id.toString().substring(0, 8));
        return id;
    }
}
