package com.jaeychoi.omnime.infrastructure.persistence.admin;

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
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 정지 칸 — 걸고 풀면 세 칸이 함께 바뀐다. 탈퇴한 사람에게는 걸리지 않는다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class AdminUserSuspensionsTest {

    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcAdminUserSuspensions suspensions;
    private UUID member;

    @BeforeEach
    void setUp() {
        suspensions = new JdbcAdminUserSuspensions(new NamedParameterJdbcTemplate(jdbc));
        member = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", member, "정지-" + member);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id = ?", member);
    }

    @Test
    void aSuspensionIsReadBackByTheRequestSideAndLiftingClearsIt() {
        Instant until = NOW.plusSeconds(3600);

        assertThat(suspensions.suspend(member, NOW, until, "욕설")).isTrue();

        assertThat(suspensions.of(member)).get().satisfies(found -> {
            assertThat(found.suspendedUntil()).isEqualTo(until);
            assertThat(found.reason()).isEqualTo("욕설");
        });
        assertThat(suspensions.lift(member)).isTrue();
        assertThat(suspensions.lift(member)).isFalse();
        assertThat(suspensions.of(member)).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT suspended_until IS NULL AND suspension_reason IS NULL FROM users WHERE id = ?",
                        Boolean.class,
                        member))
                .isTrue();
    }

    @Test
    void anIndefiniteSuspensionIsActive() {
        suspensions.suspend(member, NOW, null, "사칭");

        assertThat(suspensions.of(member)).get().satisfies(found -> {
            assertThat(found.suspendedUntil()).isNull();
            assertThat(found.active()).isTrue();
        });
    }

    @Test
    void aWithdrawnUserCannotBeSuspended() {
        jdbc.update("UPDATE users SET deleted_at = now() WHERE id = ?", member);

        assertThat(suspensions.suspend(member, NOW, null, "스팸")).isFalse();
        assertThat(suspensions.suspend(UUID.randomUUID(), NOW, null, "스팸")).isFalse();
    }
}
