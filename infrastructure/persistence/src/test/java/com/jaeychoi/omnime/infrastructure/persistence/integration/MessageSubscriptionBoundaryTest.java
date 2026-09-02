package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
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
import com.jaeychoi.omnime.domain.integration.message.MessageSubscriptionStatus;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 구독 저장의 경계. 이 저장소는 <b>목록을 통째로 받는 메서드가 둘</b>이라 빈 목록과 이미 사라진 행이
 * 곧바로 경계가 되고, 조회 열쇠가 {@code external_subscription_id} 하나뿐이라 그 문자열의 대소문자와
 * 공백이 서명 검증의 성패로 바로 이어진다.
 *
 * <p>{@link IntegrationMessagePersistenceTest}가 이미 보는 것(연동당 하나, 비밀값이 평문으로 남지
 * 않는 것, 연동과 함께 삭제)은 다시 쓰지 않는다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). 제약 위반이 트랜잭션을 롤백 전용으로
 * 만들어 감싸는 트랜잭션 안에서는 실제 동작을 재현할 수 없다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class MessageSubscriptionBoundaryTest {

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
    private IntegrationConnectionJpaRepository connectionJpaRepository;

    @Autowired
    private MessageSubscriptionJpaRepository subscriptionJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private IntegrationConnectionRepository connections;
    private MessageSubscriptionRepository subscriptions;
    private TransactionTemplate transactions;
    private UUID connectionId;
    private String hook;

    @BeforeEach
    void setUp() {
        transactions = new TransactionTemplate(transactionManager);
        connections = new JpaIntegrationConnectionRepository(connectionJpaRepository, new ReversingCipher());
        subscriptions = new JpaMessageSubscriptionRepository(subscriptionJpaRepository, new ReversingCipher());
        connectionId = newConnection();
        hook = "hook-" + UUID.randomUUID();
    }

    /**
     * 등록할 것이 없는 제공자가 있다. 설치 단위로 이미 모든 메시지를 보내 주는 쪽은 빈 목록으로
     * 들어오고, 그때 터지면 그 제공자의 연동 자체가 끝까지 가지 못한다.
     */
    @Test
    void savesNothingForAnEmptyList() {
        assertThat(subscriptions.saveAll(List.of())).isEmpty();
        assertThat(subscriptions.findAllByConnectionId(connectionId)).isEmpty();
    }

    /** 지울 것이 없는 해제도 흔하다. 빈 목록이 "전부 지우기"로 뒤집히면 남의 구독까지 날아간다. */
    @Test
    void deletesNothingForAnEmptyList() {
        subscriptions.saveAll(List.of(MessageSubscription.create(connectionId, hook, "secret-1")));

        subscriptions.deleteAll(List.of());

        assertThat(subscriptions.findAllByConnectionId(connectionId)).hasSize(1);
    }

    /**
     * 제공자 쪽에서 먼저 사라진 구독을 우리가 지우려는 경우. 해제는 되돌릴 수 없는 정리 작업이라
     * 여기서 예외가 나면 남은 뒷정리가 통째로 멈춘다.
     */
    @Test
    void ignoresASubscriptionThatIsAlreadyGone() {
        MessageSubscription kept = subscriptions
                .saveAll(List.of(MessageSubscription.create(connectionId, hook, "secret-1")))
                .getFirst();
        MessageSubscription gone = MessageSubscription.create(newConnection(), "hook-" + UUID.randomUUID(), "secret-2");

        subscriptions.deleteAll(List.of(gone));

        assertThat(subscriptions.findAllByConnectionId(connectionId))
                .extracting(MessageSubscription::id)
                .containsExactly(kept.id());
    }

    /**
     * 이벤트가 실어 오는 구독 id로 비밀값을 되찾는다. 그 조회는 대소문자를 구분하므로, 제공자가 표기를
     * 바꿔 보내면 서명 검증에 쓸 열쇠를 찾지 못하고 그 연동의 메시지가 전부 버려진다.
     */
    @Test
    void keepsTwoSubscriptionIdsThatDifferOnlyInCase() {
        String upper = hook.toUpperCase(Locale.ROOT);

        subscriptions.saveAll(List.of(MessageSubscription.create(connectionId, upper, "secret-upper")));
        subscriptions.saveAll(List.of(MessageSubscription.create(newConnection(), hook, "secret-lower")));

        assertThat(subscriptions.findByExternalSubscriptionId(hook))
                .get()
                .extracting(MessageSubscription::secret)
                .isEqualTo("secret-lower");
        assertThat(subscriptions.findByExternalSubscriptionId(upper))
                .get()
                .extracting(MessageSubscription::secret)
                .isEqualTo("secret-upper");
    }

    /** 공백도 다른 값이다. 웹훅 본문을 파싱하며 붙은 공백 하나가 비밀값 조회를 통째로 어긋나게 한다. */
    @Test
    void keepsTwoSubscriptionIdsThatDifferOnlyByATrailingSpace() {
        subscriptions.saveAll(List.of(MessageSubscription.create(connectionId, hook, "secret-plain")));
        subscriptions.saveAll(List.of(MessageSubscription.create(newConnection(), hook + " ", "secret-padded")));

        assertThat(subscriptions.findByExternalSubscriptionId(hook + " "))
                .get()
                .extracting(MessageSubscription::secret)
                .as("VARCHAR 비교는 공백을 채워 맞추지 않는다")
                .isEqualTo("secret-padded");
        assertThat(subscriptions.findByExternalSubscriptionId(hook))
                .get()
                .extracting(MessageSubscription::secret)
                .isEqualTo("secret-plain");
    }

    /**
     * 같은 구독 id가 두 연동에 걸리면 이벤트가 어느 비밀값으로 검증돼야 하는지 정할 수 없다. 판정은
     * 애플리케이션이 아니라 유니크 제약이 한다.
     */
    @Test
    void rejectsTheSameExternalSubscriptionIdOnAnotherConnection() {
        subscriptions.saveAll(List.of(MessageSubscription.create(connectionId, hook, "secret-1")));
        UUID other = newConnection();

        assertThatThrownBy(() -> subscriptions.saveAll(List.of(MessageSubscription.create(other, hook, "secret-2"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * 비밀값을 요구하지 않는 제공자에게는 빈 문자열이 온다. 컬럼이 {@code NOT NULL}이라 빈 값과 없는
     * 값은 다른 것이어야 하고, 되읽었을 때 {@code null}로 뭉개지면 서명 검증 코드가 NPE로 죽는다.
     */
    @Test
    void roundTripsAnEmptySecret() {
        subscriptions.saveAll(List.of(MessageSubscription.create(connectionId, hook, "")));

        assertThat(subscriptions.findByExternalSubscriptionId(hook))
                .get()
                .extracting(MessageSubscription::secret)
                .isNotNull()
                .isEqualTo("");
    }

    /**
     * 꺼진 구독도 목록에 남아야 한다. 그것이 행을 지우지 않고 상태만 뒤집는 이유다 — 목록에서 빠지면
     * "왜 메시지가 오지 않는가"를 설명할 것이 없어진다.
     */
    @Test
    void keepsADisabledSubscriptionInTheConnectionList() {
        MessageSubscription active = subscriptions
                .saveAll(List.of(MessageSubscription.create(connectionId, hook, "secret-1")))
                .getFirst();

        subscriptions.saveAll(List.of(active.disabled()));

        assertThat(subscriptions.findAllByConnectionId(connectionId))
                .extracting(MessageSubscription::status)
                .containsExactly(MessageSubscriptionStatus.DISABLED);
    }

    /**
     * 다시 등록한 구독은 같은 행을 갈아 끼운다. 새 행이 되면 연동당 하나 제약에 걸려 재등록 경로가
     * 통째로 막히고, 사용자는 끊긴 구독을 되살릴 방법이 없다.
     */
    @Test
    void replacesTheRowWhenTheSameSubscriptionIsSavedAgain() {
        MessageSubscription first = subscriptions
                .saveAll(List.of(MessageSubscription.create(connectionId, hook, "secret-1")))
                .getFirst();

        subscriptions.saveAll(List.of(
                new MessageSubscription(first.id(), connectionId, hook, "secret-2", MessageSubscriptionStatus.ACTIVE)));

        assertThat(subscriptions.findAllByConnectionId(connectionId))
                .extracting(MessageSubscription::id, MessageSubscription::secret)
                .containsExactly(tuple(first.id(), "secret-2"));
    }

    /**
     * 모르는 구독 id로 온 이벤트는 우리 것이 아니다. 빈 문자열도 마찬가지다 — 비어 있는 열쇠로 아무
     * 행이나 잡히면 남의 비밀값으로 서명을 검증하게 된다.
     */
    @Test
    void findsNothingForAnUnknownOrEmptyExternalSubscriptionId() {
        subscriptions.saveAll(List.of(MessageSubscription.create(connectionId, hook, "secret-1")));

        assertThat(subscriptions.findByExternalSubscriptionId("hook-nobody")).isEmpty();
        assertThat(subscriptions.findByExternalSubscriptionId("")).isEmpty();
    }

    private UUID newConnection() {
        return connections
                .save(IntegrationConnection.connect(
                        insertUser(),
                        "webex",
                        new IntegrationIdentity("webex-user-" + UUID.randomUUID(), null, null),
                        new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90)),
                        NOW))
                .id();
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

    /** 눈으로 확인할 수 있는 변환. 이 테스트는 암호화 자체를 보지 않으므로 가장 단순한 대역을 끼운다. */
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
