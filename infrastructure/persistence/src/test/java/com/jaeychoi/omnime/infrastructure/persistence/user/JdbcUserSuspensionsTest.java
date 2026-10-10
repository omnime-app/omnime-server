package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneOffset;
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

/** 요청마다 읽는 정지 — 걸려 있으면 세 칸을, 아니면 비어 있다. 비어 있는 칸의 짝이 어긋나면 표가 거절한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcUserSuspensionsTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcUserSuspensions suspensions;
    private UUID member;

    @BeforeEach
    void setUp() {
        suspensions = new JdbcUserSuspensions(new NamedParameterJdbcTemplate(jdbc));
        member = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", member, "읽기-" + member);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id = ?", member);
    }

    @Test
    void readsNothingForAnUnsuspendedUser() {
        assertThat(suspensions.of(member)).isEmpty();
    }

    @Test
    void readsTheSuspensionColumns() {
        Instant at = Instant.parse("2026-10-08T00:00:00Z");
        jdbc.update(
                "UPDATE users SET suspended_at = ?, suspended_until = ?, suspension_reason = ? WHERE id = ?",
                at.atOffset(ZoneOffset.UTC),
                at.plusSeconds(60).atOffset(ZoneOffset.UTC),
                "스팸",
                member);

        assertThat(suspensions.of(member)).get().satisfies(found -> {
            assertThat(found.suspendedAt()).isEqualTo(at);
            assertThat(found.suspendedUntil()).isEqualTo(at.plusSeconds(60));
            assertThat(found.reason()).isEqualTo("스팸");
        });
    }
}
