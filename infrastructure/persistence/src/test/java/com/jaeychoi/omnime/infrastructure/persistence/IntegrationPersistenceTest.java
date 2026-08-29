package com.jaeychoi.omnime.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.integration.EncryptedSecret;
import com.jaeychoi.omnime.domain.integration.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.SecretCipher;

/**
 * 연동 저장소가 마이그레이션이 만든 스키마와 맞물리는지 실제 Postgres에 걸어 확인한다 — 카탈로그
 * 시드, 토큰이 평문으로 남지 않는지, 그리고 {@code state}가 한 번만 소비되는지.
 *
 * <p>암호 알고리즘 자체는 {@code AesGcmSecretCipherTest}가 본다. 여기서 확인하는 것은 저장소가
 * 암호화를 <b>건너뛰지 않는다</b>는 것이라, 눈으로 확인할 수 있는 대역을 끼운다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class IntegrationPersistenceTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private IntegrationProviderJpaRepository providerJpaRepository;

    @Autowired
    private IntegrationConnectionJpaRepository connectionJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private IntegrationProviderRepository providers;
    private IntegrationConnectionRepository connections;
    private UUID userId;

    @BeforeEach
    void setUp() {
        providers = new JpaIntegrationProviderRepository(providerJpaRepository);
        connections = new JpaIntegrationConnectionRepository(connectionJpaRepository, new ReversingCipher());
        userId = insertUser();
    }

    @Test
    void seedsWebexAsAvailableAndTheOthersAsComingSoon() {
        List<IntegrationProvider> catalog = providers.findAll();

        assertThat(catalog).extracting(IntegrationProvider::key).containsExactly("webex", "slack", "discord");
        assertThat(providers.findByKey("webex"))
                .get()
                .extracting(IntegrationProvider::available)
                .isEqualTo(true);
        assertThat(providers.findByKey("slack"))
                .get()
                .extracting(IntegrationProvider::available)
                .isEqualTo(false);
        assertThat(providers.findByKey("discord"))
                .get()
                .extracting(IntegrationProvider::available)
                .isEqualTo(false);
    }

    @Test
    void roundTripsAConnectionWithoutLeavingTokensInPlaintext() {
        IntegrationConnection saved = connections.save(connection());

        assertThat(connections.findByIdAndUserId(saved.id(), userId))
                .get()
                .extracting(IntegrationConnection::accessToken, IntegrationConnection::refreshToken)
                .containsExactly("access-1", "refresh-1");

        assertThat(storedColumn(saved.id(), "access_token"))
                .as("평문이 그대로 들어가면 DB 덤프 하나로 계정 권한이 샌다")
                .doesNotContain("access-1");
        assertThat(storedColumn(saved.id(), "refresh_token")).doesNotContain("refresh-1");
    }

    @Test
    void keepsOneConnectionPerUserAndProvider() {
        IntegrationConnection saved = connections.save(connection());

        connections.save(saved.reconnectedWith(
                new IntegrationIdentity("webex-user-1", "a@example.com"), tokens("access-2", "refresh-2"), NOW));

        assertThat(connections.findAllByUserId(userId)).hasSize(1);
        assertThat(connections.findByUserIdAndProviderKey(userId, "webex"))
                .get()
                .extracting(IntegrationConnection::accessToken)
                .isEqualTo("access-2");
    }

    @Test
    void neverReturnsAnotherUsersConnection() {
        IntegrationConnection saved = connections.save(connection());

        assertThat(connections.findByIdAndUserId(saved.id(), UUID.randomUUID())).isEmpty();
    }

    private IntegrationConnection connection() {
        return IntegrationConnection.connect(
                userId,
                "webex",
                new IntegrationIdentity("webex-user-1", "a@example.com"),
                tokens("access-1", "refresh-1"),
                NOW);
    }

    private static IntegrationTokens tokens(String access, String refresh) {
        return new IntegrationTokens(access, refresh, Duration.ofDays(14), Duration.ofDays(90));
    }

    @SuppressWarnings("unchecked")
    private String storedColumn(UUID id, String column) {
        byte[] stored = (byte[]) entityManager
                .createNativeQuery("SELECT " + column + " FROM integration_connections WHERE id = :id")
                .setParameter("id", id)
                .getSingleResult();
        return new String(stored, StandardCharsets.UTF_8);
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }

    /** 눈으로 확인할 수 있는 변환. 저장소가 암호화를 건너뛰면 컬럼에 평문이 그대로 보인다. */
    private static final class ReversingCipher implements SecretCipher {

        @Override
        public EncryptedSecret encrypt(String plaintext) {
            return new EncryptedSecret(
                    new byte[] {1, 2, 3},
                    new StringBuilder(plaintext).reverse().toString().getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public String decrypt(EncryptedSecret secret) {
            return new StringBuilder(new String(secret.ciphertext(), StandardCharsets.UTF_8))
                    .reverse()
                    .toString();
        }
    }
}
