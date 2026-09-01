package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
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
import com.jaeychoi.omnime.domain.integration.message.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 수신 저장소가 마이그레이션이 만든 스키마와 맞물리는지 실제 Postgres에 걸어 확인한다 — 재전송을
 * 유니크 제약이 막는지, 구독 비밀값이 평문으로 남지 않는지, 로그인 토큰 없이 도착한 이벤트가 주인을
 * 되찾을 수 있는지.
 *
 * <p>선별이 저장 앞으로 옮겨 가면서 이 테이블에 남는 것은 통과한 메시지뿐이다. 걸린 메시지가 여기
 * 닿지 않는 것은 도메인 쪽 테스트가 지키고, 이쪽은 통과한 것이 제대로 들어가는지만 본다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). 유니크 제약 위반은 그것이 일어난 트랜잭션을
 * 롤백 전용으로 만들기 때문에, 감싸는 트랜잭션 안에서 확인하면 실제 동작(위반을 잡고 계속 진행)을
 * 재현할 수 없다. 웹훅 경로에도 감싸는 트랜잭션이 없으므로 이쪽이 실제와 같다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class IntegrationMessagePersistenceTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final Instant SENT_AT = Instant.parse("2026-08-28T23:59:00Z");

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
    private IntegrationConnectionJpaRepository connectionJpaRepository;

    @Autowired
    private MessageSubscriptionJpaRepository subscriptionJpaRepository;

    @Autowired
    private ReceivedMessageJpaRepository receivedMessageJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private IntegrationConnectionRepository connections;
    private MessageSubscriptionRepository subscriptions;
    private ReceivedMessageRepository receivedMessages;
    private TransactionTemplate transactions;
    private UUID userId;

    /** 롤백이 없어 테이블이 테스트 사이에 남는다. 외부 id는 테스트마다 새로 만들어 서로 섞이지 않게 한다. */
    private String account;

    private String hook;

    @BeforeEach
    void setUp() {
        connections = new JpaIntegrationConnectionRepository(connectionJpaRepository, new ReversingCipher());
        subscriptions = new JpaMessageSubscriptionRepository(subscriptionJpaRepository, new ReversingCipher());
        receivedMessages = new JpaReceivedMessageRepository(receivedMessageJpaRepository);
        transactions = new TransactionTemplate(transactionManager);
        userId = insertUser();
        account = "webex-user-" + UUID.randomUUID();
        hook = "hook-" + UUID.randomUUID();
    }

    /** 제공자는 응답이 늦거나 실패하면 같은 이벤트를 다시 보낸다. 재전송이 메시지를 두 개로 만들면 안 된다. */
    @Test
    void storesTheSameProviderMessageOnlyOnce() {
        IntegrationConnection connection = connections.save(connection(account));

        assertThat(receivedMessages.saveIfAbsent(message(connection.id(), "room-1", "message-1")))
                .isPresent();
        assertThat(receivedMessages.saveIfAbsent(message(connection.id(), "room-1", "message-1")))
                .as("우리 쪽 id가 달라도 같은 외부 메시지는 한 번만 들어간다")
                .isEmpty();
    }

    /**
     * 미리 보는 검사만으로는 서지 않는다 — 동시에 들어온 두 재전송은 검사를 둘 다 통과한다. 판정은
     * 유니크 제약이 하고, 저장소는 그 위반을 오류가 아니라 "이미 있다"로 읽어야 한다.
     */
    @Test
    void letsTheDatabaseRejectADuplicateThatSlippedPastTheCheck() {
        IntegrationConnection connection = connections.save(connection(account));
        receivedMessageJpaRepository.saveAndFlush(
                ReceivedMessageEntity.from(message(connection.id(), "room-1", "message-1")));

        assertThatThrownBy(() -> receivedMessageJpaRepository.saveAndFlush(
                        ReceivedMessageEntity.from(message(connection.id(), "room-1", "message-1"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 같은 방을 두 사용자가 각각 연동하면 각자 자기 일정으로 해석되어야 한다. */
    @Test
    void keepsTheSameProviderMessageOncePerConnection() {
        IntegrationConnection mine = connections.save(connection(account));
        IntegrationConnection theirs = connections.save(connection(insertUser(), account));

        assertThat(receivedMessages.saveIfAbsent(message(mine.id(), "room-1", "message-1")))
                .isPresent();
        assertThat(receivedMessages.saveIfAbsent(message(theirs.id(), "room-1", "message-1")))
                .isPresent();
    }

    /** 연동을 끊는 것은 "이 계정에서 더 이상 아무것도 가져가지 말라"는 뜻이다. 가져온 것만 남길 수 없다. */
    @Test
    void deletesReceivedMessagesAndSubscriptionsAlongWithTheConnection() {
        IntegrationConnection connection = connections.save(connection(account));
        UUID storedId = receivedMessages
                .saveIfAbsent(message(connection.id(), "room-1", "message-1"))
                .orElseThrow()
                .id();
        subscriptions.saveAll(List.of(MessageSubscription.create(connection.id(), hook, "secret-1")));

        connections.deleteById(connection.id());

        assertThat(receivedMessages.findById(storedId)).isEmpty();
        assertThat(subscriptions.findAllByConnectionId(connection.id())).isEmpty();
    }

    /**
     * 등록은 연동마다 하나다. 둘이면 같은 메시지가 두 번 배달되고 본문 조회도 두 번 난다 — 저장은 수신
     * 테이블의 유니크 제약이 막지만 그 앞의 조회는 막을 것이 없다.
     */
    @Test
    void keepsAtMostOneSubscriptionPerConnection() {
        IntegrationConnection connection = connections.save(connection(account));
        subscriptions.saveAll(List.of(MessageSubscription.create(connection.id(), hook, "secret-1")));

        assertThatThrownBy(() -> subscriptions.saveAll(
                        List.of(MessageSubscription.create(connection.id(), "another-" + hook, "secret-2"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 이 비밀값이 새면 아무나 우리 수신 엔드포인트에 가짜 메시지를 넣을 수 있다. */
    @Test
    void roundTripsASubscriptionWithoutLeavingItsSecretInPlaintext() {
        IntegrationConnection connection = connections.save(connection(account));

        MessageSubscription saved = subscriptions
                .saveAll(List.of(MessageSubscription.create(connection.id(), hook, "secret-1")))
                .getFirst();

        assertThat(subscriptions.findByExternalSubscriptionId(hook))
                .get()
                .extracting(MessageSubscription::secret)
                .isEqualTo("secret-1");
        assertThat(storedSecret(saved.id())).doesNotContain("secret-1");
    }

    /** 웹훅 요청에는 로그인 토큰이 없다. 주인을 되찾는 열쇠는 제공자 쪽 계정뿐이다. */
    @Test
    void findsEveryConnectionForAnExternalAccountWithoutKnowingTheUser() {
        connections.save(connection(account));
        connections.save(connection(insertUser(), account));
        connections.save(connection("someone-else-" + account));

        assertThat(connections.findAllByProviderKeyAndExternalAccountId("webex", account))
                .hasSize(2);
        assertThat(connections.findAllByProviderKeyAndExternalAccountId("webex", "nobody"))
                .isEmpty();
    }

    /** 통과한 메시지는 해석이 본문을 읽는다. 점수도 함께 남아야 앵커를 고칠 때 통과선을 되짚을 수 있다. */
    @Test
    void storesTheBodyAndTheScoreOfAnAcceptedMessage() {
        IntegrationConnection connection = connections.save(connection(account));

        ReceivedMessage stored = receivedMessages
                .saveIfAbsent(message(connection.id(), "room-1", "message-1", 0.42f))
                .orElseThrow();

        assertThat(receivedMessages.findById(stored.id()))
                .get()
                .extracting(ReceivedMessage::relevanceScore, ReceivedMessage::body)
                .containsExactly(0.42f, "내일 3시에 회의");
    }

    /** 판정하지 못한 것은 점수가 없다. 컬럼이 비는 것과 0점이 구분돼야 분포를 다시 그을 수 있다. */
    @Test
    void storesAnAcceptedMessageThatCouldNotBeScored() {
        IntegrationConnection connection = connections.save(connection(account));

        ReceivedMessage stored = receivedMessages
                .saveIfAbsent(message(connection.id(), "room-1", "message-1", null))
                .orElseThrow();

        assertThat(receivedMessages.findById(stored.id()))
                .get()
                .extracting(ReceivedMessage::relevanceScore)
                .isNull();
    }

    private IntegrationConnection connection(String externalAccountId) {
        return connection(userId, externalAccountId);
    }

    private IntegrationConnection connection(UUID owner, String externalAccountId) {
        return IntegrationConnection.connect(
                owner,
                "webex",
                new IntegrationIdentity(externalAccountId, "a@example.com", null),
                new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90)),
                NOW);
    }

    private static ReceivedMessage message(UUID connectionId, String externalRoomId, String externalMessageId) {
        return message(connectionId, externalRoomId, externalMessageId, 0.42f);
    }

    private static ReceivedMessage message(
            UUID connectionId, String externalRoomId, String externalMessageId, Float relevanceScore) {
        return ReceivedMessage.accepted(
                new ScreeningCandidate(connectionId, externalRoomId, externalMessageId, "내일 3시에 회의", SENT_AT, NOW),
                relevanceScore);
    }

    private String storedSecret(UUID id) {
        byte[] stored = transactions.execute(status -> (byte[]) entityManager
                .createNativeQuery("SELECT secret FROM integration_message_subscriptions WHERE id = :id")
                .setParameter("id", id)
                .getSingleResult());
        return new String(stored, StandardCharsets.UTF_8);
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate());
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
