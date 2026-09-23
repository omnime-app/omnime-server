package com.jaeychoi.omnime.infrastructure.persistence.appversion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.appversion.AppVersionPolicy;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 마이그레이션이 심은 행을 실제 스키마에서 읽고 고친다. 심은 값은 아무도 막지 않아야 하고, 모양이 틀린 버전은 콘솔을
 * 거치지 않은 길로 들어와도 표가 받지 않아야 한다 — 틀린 값 하나가 모든 앱을 막는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class AppVersionPolicyRepositoryBoundaryTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcAppVersionPolicyRepository policies;

    @BeforeEach
    void setUp() {
        policies = new JdbcAppVersionPolicyRepository(jdbc);
    }

    @Test
    void theSeededIosPolicyBlocksNobody() {
        AppVersionPolicy ios = policies.find("ios").orElseThrow();

        assertThat(ios.minimumVersion()).isEqualTo("0.0.0");
        assertThat(ios.latestVersion()).isEqualTo("0.0.0");
        assertThat(policies.findAll()).extracting(AppVersionPolicy::platform).containsExactly("ios");
    }

    @Test
    void savesANewPolicyAndMovesTheTimestamp() {
        var before = policies.find("ios").orElseThrow().updatedAt();

        assertThat(policies.update("ios", "1.6", "1.7.0")).isTrue();

        AppVersionPolicy ios = policies.find("ios").orElseThrow();
        assertThat(ios.minimumVersion()).isEqualTo("1.6");
        assertThat(ios.latestVersion()).isEqualTo("1.7.0");
        assertThat(ios.updatedAt()).isAfterOrEqualTo(before);
    }

    @Test
    void doesNotCreateAPlatformThatIsNotThere() {
        assertThat(policies.update("android", "1.0", "1.0")).isFalse();
        assertThat(policies.find("android")).isEmpty();
    }

    @Test
    void theTableRefusesAVersionThatIsNotNumbers() {
        assertThatThrownBy(() -> policies.update("ios", "v1.6", "1.7"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
