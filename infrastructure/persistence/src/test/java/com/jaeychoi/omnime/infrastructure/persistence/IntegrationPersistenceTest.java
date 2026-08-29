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
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.integration.EncryptedSecret;
import com.jaeychoi.omnime.domain.integration.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.IntegrationRoomRepository;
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
    private IntegrationRoomJpaRepository roomJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private IntegrationProviderRepository providers;
    private IntegrationConnectionRepository connections;
    private IntegrationRoomRepository rooms;
    private UUID userId;

    @BeforeEach
    void setUp() {
        providers = new JpaIntegrationProviderRepository(providerJpaRepository);
        connections = new JpaIntegrationConnectionRepository(connectionJpaRepository, new ReversingCipher());
        rooms = new JpaIntegrationRoomRepository(roomJpaRepository, new TransactionTemplate(transactionManager));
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

    /**
     * 다중 연결 가능 여부는 제공자의 성질이지 앱의 지식이 아니다. Slack 토큰은 워크스페이스 하나에만
     * 통해서 여러 번 연동해야 하고, Webex는 계정이 하나뿐이다.
     */
    @Test
    void seedsOnlySlackAsConnectableMoreThanOnce() {
        assertThat(providers.findAll())
                .extracting(IntegrationProvider::key, IntegrationProvider::supportsMultiple)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("webex", false),
                        org.assertj.core.groups.Tuple.tuple("slack", true),
                        org.assertj.core.groups.Tuple.tuple("discord", false));
    }

    /**
     * Slack 토큰은 워크스페이스 하나에만 통한다. (user_id, provider_key)만 유니크면 두 번째
     * 워크스페이스가 첫 번째를 덮어쓰고, 앞의 워크스페이스는 읽을 방법이 사라진다.
     */
    @Test
    void keepsOneConnectionPerAccountNotPerProvider() {
        connections.save(slackConnection("T1:U1", "회사"));
        connections.save(slackConnection("T2:U1", "사이드"));

        assertThat(connections.findAllByUserId(userId))
                .extracting(IntegrationConnection::accountLabel)
                .containsExactly("회사", "사이드");
    }

    /** 사용자가 고른 방은 연동에 딸려 있다. 연동이 사라지면 그 선택은 아무 의미가 없다. */
    @Test
    void deletesTheChosenRoomsAlongWithTheConnection() {
        IntegrationConnection saved = connections.save(connection());
        rooms.replaceAll(saved.id(), List.of(new IntegrationRoom("room-1", "Sprint 0")));

        connections.deleteById(saved.id());

        assertThat(rooms.findAllByConnectionId(saved.id())).isEmpty();
    }

    /** 전체 교체다. 같은 방을 다시 골라도 유니크 제약에 걸리지 않아야 한다. */
    @Test
    void replacesTheWholeRoomSelectionIncludingRoomsChosenAgain() {
        IntegrationConnection saved = connections.save(connection());
        rooms.replaceAll(
                saved.id(), List.of(new IntegrationRoom("room-1", "Sprint 0"), new IntegrationRoom("room-2", "잡담")));

        rooms.replaceAll(
                saved.id(), List.of(new IntegrationRoom("room-1", "Sprint 1"), new IntegrationRoom("room-3", "공지")));

        assertThat(rooms.findAllByConnectionId(saved.id()))
                .as("이름이 바뀐 방은 새 이름으로 남고, 빠진 방은 사라진다")
                .containsExactlyInAnyOrder(
                        new IntegrationRoom("room-1", "Sprint 1"), new IntegrationRoom("room-3", "공지"));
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

    /**
     * 만료 시각을 주지 않는 제공자가 있다(Slack). NOT NULL로 두면 그런 연결을 아예 저장할 수 없고,
     * 문서에 적힌 수명을 지어 넣으면 멀쩡한 연동이 갱신 대상이 되어 재동의로 떨어진다.
     */
    @Test
    void storesAConnectionWhoseAccessTokenHasNoExpiry() {
        IntegrationConnection saved = connections.save(IntegrationConnection.connect(
                userId,
                "slack",
                new IntegrationIdentity("U065VRX1T0", null, "Omnime"),
                new IntegrationTokens("xoxp-user-1", null, null, null),
                NOW));

        assertThat(connections.findByIdAndUserId(saved.id(), userId))
                .get()
                .extracting(
                        IntegrationConnection::accessTokenExpiresAt,
                        IntegrationConnection::refreshToken,
                        IntegrationConnection::email)
                .containsExactly(null, null, null);
    }

    @Test
    void keepsOneConnectionPerUserAndProvider() {
        IntegrationConnection saved = connections.save(connection());

        connections.save(saved.reconnectedWith(
                new IntegrationIdentity("webex-user-1", "a@example.com", null), tokens("access-2", "refresh-2"), NOW));

        assertThat(connections.findAllByUserId(userId)).hasSize(1);
        assertThat(connections.findByUserIdAndProviderKeyAndExternalAccountId(userId, "webex", "webex-user-1"))
                .get()
                .extracting(IntegrationConnection::accessToken)
                .isEqualTo("access-2");
    }

    @Test
    void neverReturnsAnotherUsersConnection() {
        IntegrationConnection saved = connections.save(connection());

        assertThat(connections.findByIdAndUserId(saved.id(), UUID.randomUUID())).isEmpty();
    }

    private IntegrationConnection slackConnection(String externalAccountId, String label) {
        return IntegrationConnection.connect(
                userId,
                "slack",
                new IntegrationIdentity(externalAccountId, null, label),
                new IntegrationTokens("xoxp-" + externalAccountId, null, null, null),
                NOW);
    }

    private IntegrationConnection connection() {
        return IntegrationConnection.connect(
                userId,
                "webex",
                new IntegrationIdentity("webex-user-1", "a@example.com", null),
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
