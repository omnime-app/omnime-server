package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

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

import com.jaeychoi.omnime.domain.integration.connection.EncryptedSecret;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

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
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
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

    /**
     * available은 마이그레이션이 소유하는 DB 고정값이라 손으로 UPDATE해도 아무것도 알려 주지 않는다.
     * 실제로 slack이 그렇게 어긋났다 — V21이 FALSE로 넣은 뒤 켜는 마이그레이션이 없는데 로컬 DB만
     * 손으로 TRUE가 되어 있었고, 새 환경에 배포해야 "준비 중"으로 드러났을 상태였다. V33이 셋을 모두
     * 켰고, 이 테스트가 그 사실을 Testcontainers의 빈 DB에 마이그레이션만 적용한 결과로 고정한다.
     */
    @Test
    void seedsEveryCatalogProviderAsAvailable() {
        List<IntegrationProvider> catalog = providers.findAllByKind(IntegrationProviderKind.MESSENGER);

        assertThat(catalog).extracting(IntegrationProvider::key).containsExactly("webex", "slack", "discord");
        assertThat(catalog)
                .as("V33 이후 카탈로그에 준비 중으로 남은 제공자는 없다")
                .extracting(IntegrationProvider::available)
                .containsOnly(true);
    }

    /**
     * 캘린더 제공자는 같은 카탈로그에 kind로만 갈라져 들어간다. 메신저 목록에 섞이면 이미 배포된 앱의
     * 연동하기 화면에 캘린더 행이 뜬다 — 마이그레이션이 기존 세 행을 MESSENGER로 두는 것이 그것을
     * 막는다.
     */
    @Test
    void keepsCalendarProvidersOutOfTheMessengerCatalog() {
        assertThat(providers.findAllByKind(IntegrationProviderKind.CALENDAR))
                .extracting(IntegrationProvider::key, IntegrationProvider::available)
                .containsExactly(tuple("apple_local", true));
        assertThat(providers.findAllByKind(IntegrationProviderKind.MESSENGER))
                .extracting(IntegrationProvider::key)
                .doesNotContain("apple_local");
    }

    /**
     * 목록 행에 붙는 제약 문구는 제공자마다 확실성이 다르다. Discord는 서버 관리 권한이 없으면
     * 확정적으로 못 하므로 단정하고, Slack은 워크스페이스 정책에 달려 있어 단정하면 승인이 필요 없는
     * 사용자에게 거짓이 된다. Webex는 목록 단계에서 알릴 제약이 없어 비어 있다.
     *
     * <p>consent_notice와 같은 컬럼이 아니라는 것도 여기서 고정한다. 둘이 합쳐지면 목록 행에 알럿
     * 문장이 들어가거나 알럿이 한 줄로 줄어 설명을 잃는다.
     */
    @Test
    void seedsAShortRequirementNoticeOnlyForProvidersThatHaveOne() {
        List<IntegrationProvider> catalog = providers.findAllByKind(IntegrationProviderKind.MESSENGER);

        assertThat(catalog)
                .extracting(IntegrationProvider::key, IntegrationProvider::requirementNotice)
                .containsExactly(
                        tuple("webex", null), tuple("slack", "관리자 승인 필요할 수 있음"), tuple("discord", "서버 관리 권한 필요"));
        assertThat(providers.findByKey("slack").orElseThrow())
                .as("목록에 붙는 한 줄과 누른 뒤 뜨는 알럿은 다른 값이다")
                .extracting(IntegrationProvider::consentNotice)
                .isNotEqualTo("관리자 승인 필요할 수 있음");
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

    /**
     * 주기적인 터치가 대상을 고르는 질의. 규칙이 셋이고 인메모리 대역과 어긋나면 도메인 테스트가
     * 거짓말을 하므로, 실제 SQL 위에서 같은 규칙을 고정한다.
     *
     * <p>특히 <b>만료가 없는 토큰이 SQL에서 어떻게 빠지는지</b>가 여기서만 증명된다 — 도메인 대역은
     * {@code null} 검사를 손으로 쓰지만 SQL은 {@code NULL <= ?}가 참이 아니라는 성질로 뺀다.
     */
    @Test
    void findsOnlyConnectedConnectionsWithAnExpiringAccessTokenSoonestFirst() {
        IntegrationConnection later = connections.save(webexConnection("later", Duration.ofHours(5)));
        IntegrationConnection sooner = connections.save(webexConnection("sooner", Duration.ofHours(1)));
        connections.save(webexConnection("beyond-window", Duration.ofDays(3)));
        connections.save(webexConnection("no-expiry", null));
        connections.save(webexConnection("reconsent", Duration.ofHours(1)).needingReconsent());

        assertThat(connections.findConnectedExpiringBefore(NOW.plus(Duration.ofHours(6)), 10))
                .extracting(IntegrationConnection::id)
                .containsExactly(sooner.id(), later.id());
    }

    /** 상한에 걸려 잘리는 쪽은 언제나 덜 급한 연동이어야 한다. */
    @Test
    void limitsTheRefreshBatchToTheMostUrgentConnections() {
        connections.save(webexConnection("later", Duration.ofHours(5)));
        IntegrationConnection sooner = connections.save(webexConnection("sooner", Duration.ofHours(1)));

        assertThat(connections.findConnectedExpiringBefore(NOW.plus(Duration.ofHours(6)), 1))
                .extracting(IntegrationConnection::id)
                .containsExactly(sooner.id());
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

    private IntegrationConnection webexConnection(String name, Duration accessTokenLife) {
        return IntegrationConnection.connect(
                userId,
                "webex",
                new IntegrationIdentity(name, null, null),
                new IntegrationTokens("access-" + name, "refresh-" + name, accessTokenLife, Duration.ofDays(90)),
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
