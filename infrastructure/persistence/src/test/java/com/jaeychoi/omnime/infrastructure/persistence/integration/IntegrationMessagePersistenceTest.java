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
import com.jaeychoi.omnime.domain.integration.message.InboundMessage;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageRef;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageScreening;
import com.jaeychoi.omnime.domain.integration.message.MessageScreeningStatus;
import com.jaeychoi.omnime.domain.integration.message.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 수신 저장소가 마이그레이션이 만든 스키마와 맞물리는지 실제 Postgres에 걸어 확인한다 — 재전송을
 * 유니크 제약이 막는지, 구독 비밀값이 평문으로 남지 않는지, 로그인 토큰 없이 도착한 이벤트가 주인을
 * 되찾을 수 있는지, 그리고 선별 결과를 적는 UPDATE가 본문을 지우고 이미 끝난 행은 건드리지 않는지.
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

    /**
     * 롤백이 없어 다른 테스트가 넣은 행이 그대로 남는다. 스윕 질의를 보는 테스트만 이 시각을 쓰고
     * 임계값을 그 바로 뒤에 두어, {@link #NOW}에 들어온 남의 행이 결과에 섞이지 않게 한다.
     */
    private static final Instant LONG_AGO = Instant.parse("2026-08-01T00:00:00Z");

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
        receivedMessages.saveIfAbsent(message(connection.id(), "room-1", "message-1"));
        subscriptions.saveAll(List.of(MessageSubscription.create(connection.id(), hook, "secret-1")));

        connections.deleteById(connection.id());

        assertThat(receivedMessages.existsByConnectionIdAndExternalMessageId(connection.id(), "message-1"))
                .isFalse();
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

    /** 걸러 낸 메시지는 행을 남기고 본문만 지운다. 지우면 재전송이 같은 잡담을 다시 임베딩한다. */
    @Test
    void clearsTheBodyOfARejectedMessageButKeepsTheRowAndTheScore() {
        IntegrationConnection connection = connections.save(connection(account));
        ReceivedMessage stored = receivedMessages
                .saveIfAbsent(message(connection.id(), "room-1", "message-1"))
                .orElseThrow();

        receivedMessages.markRejected(stored.id(), -0.42f);

        assertThat(receivedMessages.findById(stored.id()))
                .get()
                .extracting(ReceivedMessage::screeningStatus, ReceivedMessage::relevanceScore, ReceivedMessage::body)
                .containsExactly(MessageScreeningStatus.REJECTED, -0.42f, null);
    }

    /** 통과한 메시지는 해석이 본문을 읽는다. 점수만 적히고 본문은 그대로여야 한다. */
    @Test
    void keepsTheBodyOfAnAcceptedMessageAndRecordsItsScore() {
        IntegrationConnection connection = connections.save(connection(account));
        ReceivedMessage stored = receivedMessages
                .saveIfAbsent(message(connection.id(), "room-1", "message-1"))
                .orElseThrow();

        receivedMessages.markAccepted(stored.id(), 0.42f);

        assertThat(receivedMessages.findById(stored.id()))
                .get()
                .extracting(ReceivedMessage::screeningStatus, ReceivedMessage::relevanceScore, ReceivedMessage::body)
                .containsExactly(MessageScreeningStatus.ACCEPTED, 0.42f, "내일 3시에 회의");
    }

    /**
     * 큐는 같은 id를 두 번 줄 수 있고 스윕과 워커가 같은 메시지를 동시에 집을 수도 있다. 뒤늦은 쪽이
     * 앞선 판정을 덮으면 이미 해석으로 넘어간 메시지의 본문이 사라진다.
     */
    @Test
    void leavesAMessageThatWasAlreadySettledAlone() {
        IntegrationConnection connection = connections.save(connection(account));
        ReceivedMessage accepted = receivedMessages
                .saveIfAbsent(message(connection.id(), "room-1", "message-1"))
                .orElseThrow();
        ReceivedMessage rejected = receivedMessages
                .saveIfAbsent(message(connection.id(), "room-1", "message-2"))
                .orElseThrow();
        receivedMessages.markAccepted(accepted.id(), 0.42f);
        receivedMessages.markRejected(rejected.id(), -0.42f);

        receivedMessages.markRejected(accepted.id(), -0.99f);
        receivedMessages.markAccepted(rejected.id(), 0.99f);

        assertThat(receivedMessages.findById(accepted.id()))
                .get()
                .extracting(ReceivedMessage::screeningStatus, ReceivedMessage::relevanceScore, ReceivedMessage::body)
                .containsExactly(MessageScreeningStatus.ACCEPTED, 0.42f, "내일 3시에 회의");
        assertThat(receivedMessages.findById(rejected.id()))
                .get()
                .extracting(ReceivedMessage::screeningStatus, ReceivedMessage::relevanceScore)
                .containsExactly(MessageScreeningStatus.REJECTED, -0.42f);
    }

    /** 스윕이 되찾는 것은 아직 안 본 것뿐이다. 끝난 메시지까지 집으면 지난 메시지가 통째로 다시 돈다. */
    @Test
    void findsOnlyPendingMessagesOlderThanTheThreshold() {
        IntegrationConnection connection = connections.save(connection(account));
        ReceivedMessage stale = receivedMessages
                .saveIfAbsent(message(connection.id(), "room-1", "message-1", LONG_AGO))
                .orElseThrow();
        receivedMessages.saveIfAbsent(message(connection.id(), "room-1", "message-2"));
        ReceivedMessage settled = receivedMessages
                .saveIfAbsent(message(connection.id(), "room-1", "message-3", LONG_AGO))
                .orElseThrow();
        receivedMessages.markAccepted(settled.id(), 0.42f);

        assertThat(receivedMessages.findPendingScreeningBefore(LONG_AGO.plus(Duration.ofMinutes(1)), 10))
                .containsExactly(stale.id());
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
        return message(connectionId, externalRoomId, externalMessageId, NOW);
    }

    private static ReceivedMessage message(
            UUID connectionId, String externalRoomId, String externalMessageId, Instant receivedAt) {
        return ReceivedMessage.receive(
                connectionId,
                new InboundMessage(
                        new InboundMessageRef("webex-user-1", externalRoomId, externalMessageId, SENT_AT), "내일 3시에 회의"),
                InboundMessageScreening.undecidable(),
                receivedAt);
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
