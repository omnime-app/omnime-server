package com.jaeychoi.omnime.infrastructure.persistence.billing;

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

import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrant;
import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 관리자가 준 권한을 실제 스키마에 건다. "살아 있는 회원일 때만"이 SQL 한 문장에 들어 있다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class EntitlementGrantRepositoryBoundaryTest {

    private static final Instant STARTS = Instant.parse("2026-09-19T00:00:00Z");
    private static final Instant ENDS = Instant.parse("2026-10-19T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcEntitlementGrantRepository grants;
    private UUID adminId;

    @BeforeEach
    void setUp() {
        grants = new JdbcEntitlementGrantRepository(jdbc);
        adminId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', 'OPERATOR', 'ACTIVE')",
                adminId,
                "operator-" + adminId + "@omnime.test");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM entitlement_grants");
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM admins");
    }

    @Test
    void keepsAGrantAndRevokesItOnce() {
        UUID userId = newUser(false);
        EntitlementGrant grant = grant(userId);

        assertThat(grants.save(grant)).isTrue();
        assertThat(grants.findAllByUserId(userId)).containsExactly(grant);

        Instant revokedAt = Instant.parse("2026-09-20T00:00:00Z");
        assertThat(grants.revoke(userId, grant.id(), revokedAt)).isTrue();
        assertThat(grants.revoke(userId, grant.id(), revokedAt))
                .as("이미 거둔 것은 다시 거두지 않는다")
                .isFalse();
        assertThat(grants.findAllByUserId(userId).getFirst().revokedAt()).isEqualTo(revokedAt);
    }

    @Test
    void givesNothingToAWithdrawnMember() {
        UUID withdrawn = newUser(true);

        assertThat(grants.save(grant(withdrawn))).isFalse();
        assertThat(grants.findAllByUserId(withdrawn)).isEmpty();
    }

    /** 다른 회원의 권한 ID를 짚어 거둘 수 없다. */
    @Test
    void doesNotRevokeSomeoneElsesGrant() {
        UUID owner = newUser(false);
        EntitlementGrant grant = grant(owner);
        grants.save(grant);

        assertThat(grants.revoke(newUser(false), grant.id(), STARTS)).isFalse();
    }

    private EntitlementGrant grant(UUID userId) {
        return new EntitlementGrant(UUID.randomUUID(), userId, Entitlement.PLUS, STARTS, ENDS, "보상", adminId, null);
    }

    private UUID newUser(boolean withdrawn) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname, deleted_at) VALUES (?, 'Asia/Seoul', ?, ?)",
                id,
                "grant-" + id.toString().substring(0, 8),
                withdrawn ? java.sql.Timestamp.from(STARTS) : null);
        return id;
    }
}
