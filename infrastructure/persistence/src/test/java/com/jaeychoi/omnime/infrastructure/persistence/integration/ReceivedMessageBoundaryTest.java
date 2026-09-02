package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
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
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 받아 둔 메시지의 경계. 멱등성이 걸린 유니크 제약, 컬럼 상한, 그리고 <b>시각의 해상도</b>를 실제
 * Postgres 위에서 확인한다.
 *
 * <p>이 저장소에는 시각 범위로 긁는 질의가 없다 — 마이그레이션이 만들어 둔
 * {@code (connection_id, external_room_id, occurred_at)} 인덱스를 쓰는 코드가 아직 없고, 포트는
 * {@code findById}와 {@code saveIfAbsent} 둘뿐이다. 그래서 여기서는 <b>그 범위 질의가 붙었을 때
 * 무엇을 밟게 되는지</b>를 미리 못 박는다: DB에 들어간 시각은 마이크로초 격자에 스냅되므로, 인메모리
 * 대역이 통과시키는 나노초 단위의 경계 비교가 여기서는 다르게 끝난다.
 *
 * <p>{@link IntegrationMessagePersistenceTest}가 이미 보는 것(재전송 한 번만 저장, 연동별 분리,
 * 함께 삭제, 점수 유무)은 다시 쓰지 않는다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). 제약 위반이 트랜잭션을 롤백 전용으로
 * 만들기 때문에 감싸는 트랜잭션 안에서는 "위반을 잡고 계속 진행"하는 실제 동작을 재현할 수 없다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ReceivedMessageBoundaryTest {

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
    private ReceivedMessageJpaRepository receivedMessageJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private ReceivedMessageRepository receivedMessages;
    private TransactionTemplate transactions;
    private UUID connectionId;

    @BeforeEach
    void setUp() {
        IntegrationConnectionRepository connections =
                new JpaIntegrationConnectionRepository(connectionJpaRepository, new ReversingCipher());
        receivedMessages = new JpaReceivedMessageRepository(receivedMessageJpaRepository);
        transactions = new TransactionTemplate(transactionManager);
        connectionId = connections.save(connection(insertUser())).id();
    }

    /**
     * 유니크 제약은 대소문자를 구분한다. 제공자가 같은 메시지의 id를 대소문자만 바꿔 재전송하면
     * 멱등성이 통째로 무너지고 같은 대화가 두 번 해석된다 — 사용자에게는 같은 제안이 두 개 뜬다.
     */
    @Test
    void treatsExternalMessageIdsThatDifferOnlyInCaseAsDifferentMessages() {
        assertThat(receivedMessages.saveIfAbsent(message("room-1", "MSG-1"))).isPresent();

        assertThat(receivedMessages.saveIfAbsent(message("room-1", "msg-1")))
                .as("대소문자만 다른 id는 DB가 다른 값으로 본다 — 정규화는 저장소 앞에서 끝나야 한다")
                .isPresent();
    }

    /**
     * 공백도 마찬가지다. 웹훅 본문을 파싱하면서 id 끝에 개행이나 공백이 하나 붙는 것은 흔한 사고이고,
     * 그 순간 재전송을 막는 유일한 지점이 조용히 일을 멈춘다.
     */
    @Test
    void treatsATrailingSpaceInTheExternalMessageIdAsADifferentMessage() {
        assertThat(receivedMessages.saveIfAbsent(message("room-1", "msg-1"))).isPresent();

        assertThat(receivedMessages.saveIfAbsent(message("room-1", "msg-1 ")))
                .as("VARCHAR 비교는 공백을 채워 맞추지 않는다. 'msg-1 '은 'msg-1'이 아니다")
                .isPresent();
    }

    /** 빈 문자열은 "없음"이 아니라 값이다. 제공자가 id를 비워 보내면 두 번째부터는 전부 중복으로 버려진다. */
    @Test
    void treatsAnEmptyExternalMessageIdAsAValueThatCanOnlyBeStoredOnce() {
        assertThat(receivedMessages.saveIfAbsent(message("room-1", ""))).isPresent();

        assertThat(receivedMessages.saveIfAbsent(message("room-2", "")))
                .as("빈 id가 하나라도 들어오면 그 연동의 다음 빈 id는 전부 사라진다")
                .isEmpty();
    }

    /**
     * 유니크 제약에 방이 들어 있지 않다. 제공자가 방 안에서만 유일한 메시지 번호를 쓰면(순번 방식)
     * 다른 방의 멀쩡한 메시지가 "재전송"으로 버려진다.
     */
    @Test
    void dropsAMessageFromAnotherRoomThatReusesTheSameExternalMessageId() {
        assertThat(receivedMessages.saveIfAbsent(message("room-1", "1"))).isPresent();

        assertThat(receivedMessages.saveIfAbsent(message("room-2", "1")))
                .as("멱등 키가 (connection_id, external_message_id)뿐이라 방이 달라도 같은 메시지로 본다")
                .isEmpty();
    }

    /** 컬럼 상한은 VARCHAR(255)다. 딱 맞는 길이는 잘리지도 거절되지도 않고 그대로 돌아와야 한다. */
    @Test
    void storesAnExternalMessageIdExactlyAtTheColumnLimit() {
        String atLimit = "m".repeat(255);

        ReceivedMessage stored =
                receivedMessages.saveIfAbsent(message("room-1", atLimit)).orElseThrow();

        assertThat(receivedMessages.findById(stored.id()))
                .get()
                .extracting(ReceivedMessage::externalMessageId)
                .isEqualTo(atLimit);
    }

    /**
     * 상한을 한 글자 넘기면 삽입이 실패한다. 그런데 {@code saveIfAbsent}는 모든
     * {@link DataIntegrityViolationException}을 "이미 있다"로 읽으므로, <b>저장되지 않은 메시지가
     * 중복과 구분되지 않는다.</b> 호출자는 빈 값을 받고 정상 종료로 처리하고, 메시지는 로그 한 줄도
     * 없이 사라진다.
     *
     * <p>같은 뿌리의 사고가 하나 더 있다: 워커가 판정하는 사이에 사용자가 연동을 끊으면 외래 키 위반이
     * 나는데 그것도 같은 자리에서 "이미 있다"가 된다. 중복만 삼키려면 잡는 예외를 좁혀야 한다.
     */
    @Test
    void doesNotReportAnOversizedExternalMessageIdAsADuplicate() {
        assertThatThrownBy(() -> receivedMessages.saveIfAbsent(message("room-1", "m".repeat(256))))
                .as("길이 초과는 재전송이 아니다. 중복으로 삼키면 메시지가 조용히 사라진다")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * 걸러 낸 메시지의 자리는 빈 문자열이 아니라 NULL이어야 한다고 마이그레이션이 못 박아 두었다.
     * 그래야 "본문을 지웠다"와 "본문이 비어 온다"가 구분된다. 빈 본문이 NULL로 뭉개지면 통과한 메시지가
     * 걸러진 것처럼 보인다.
     */
    @Test
    void keepsAnEmptyBodyDistinctFromAMissingOne() {
        ReceivedMessage empty = receivedMessages
                .saveIfAbsent(message("room-1", "msg-empty", "", 0.42f, SENT_AT))
                .orElseThrow();
        ReceivedMessage absent = receivedMessages
                .saveIfAbsent(message("room-1", "msg-absent", null, 0.42f, SENT_AT))
                .orElseThrow();

        assertThat(receivedMessages.findById(empty.id()))
                .get()
                .extracting(ReceivedMessage::body)
                .isEqualTo("");
        assertThat(receivedMessages.findById(absent.id()))
                .get()
                .extracting(ReceivedMessage::body)
                .isNull();
    }

    /**
     * 점수는 두 유사도의 차라서 0과 음수가 정상값이다. 0을 "판정하지 못했다"(NULL)와 같이 다루면
     * 통과선을 다시 그을 때 분포의 한가운데가 통째로 사라진다.
     */
    @Test
    void keepsAZeroOrNegativeScoreDistinctFromNoScore() {
        ReceivedMessage zero = receivedMessages
                .saveIfAbsent(message("room-1", "msg-zero", "내일 3시에 회의", 0.0f, SENT_AT))
                .orElseThrow();
        ReceivedMessage negative = receivedMessages
                .saveIfAbsent(message("room-1", "msg-negative", "내일 3시에 회의", -1.0f, SENT_AT))
                .orElseThrow();

        assertThat(receivedMessages.findById(zero.id()))
                .get()
                .extracting(ReceivedMessage::relevanceScore)
                .isEqualTo(0.0f);
        assertThat(receivedMessages.findById(negative.id()))
                .get()
                .extracting(ReceivedMessage::relevanceScore)
                .as("REAL은 음수를 0으로 잘라 내지 않는다")
                .isEqualTo(-1.0f);
    }

    /**
     * <b>시각 범위 질의가 밟게 될 경계.</b> {@code Instant}는 나노초까지 들고 있지만 {@code TIMESTAMPTZ}는
     * 마이크로초까지다. Postgres는 입력을 <b>반올림</b>하므로, 저장한 시각이 원본보다 <b>뒤로 밀릴 수
     * 있다.</b> 그 상태에서 {@code occurred_at <= :to} 같은 등호 경계를 쓰면 범위 밖의 행이 안으로
     * 들어오거나 그 반대가 된다.
     *
     * <p>인메모리 대역은 이것을 재현하지 못한다 — 거기서는 나노초가 그대로 남아 언제나 통과한다.
     * 시각의 동등 비교를 계약으로 삼지 않아야 하는 이유가 여기 있다.
     */
    @Test
    void snapsSubMicrosecondTimesToTheDatabaseGrid() {
        Instant withNanos = Instant.parse("2026-08-28T23:59:00.123456789Z");

        ReceivedMessage stored = receivedMessages
                .saveIfAbsent(message("room-1", "msg-nanos", "내일 3시에 회의", 0.42f, withNanos))
                .orElseThrow();

        assertThat(receivedMessages.findById(stored.id()).orElseThrow().occurredAt())
                .as("마이크로초 아래는 남지 않고, 반올림이라 원본보다 미래가 된다")
                .isEqualTo(Instant.parse("2026-08-28T23:59:00.123457Z"))
                .isAfter(withNanos);
    }

    /**
     * 제공자의 시계는 우리 시계가 아니다. 발생 시각이 수신 시각보다 미래인 메시지도 오고, epoch 이전
     * 값이나 아주 먼 미래도 온다 — 저장소는 그것을 거절하지 않는다. 범위 질의를 붙일 때 "발생 시각이
     * 수신 시각보다 앞선다"를 전제로 삼으면 안 된다는 뜻이다.
     */
    @Test
    void storesAnOccurrenceTimeThatIsBeforeTheEpochOrAfterTheReceivedTime() {
        Instant beforeEpoch = Instant.parse("1969-12-31T23:59:59.999999Z");
        Instant farFuture = Instant.parse("9999-12-31T23:59:59.999999Z");

        ReceivedMessage past = receivedMessages
                .saveIfAbsent(message("room-1", "msg-past", "내일 3시에 회의", 0.42f, beforeEpoch))
                .orElseThrow();
        ReceivedMessage future = receivedMessages
                .saveIfAbsent(message("room-1", "msg-future", "내일 3시에 회의", 0.42f, farFuture))
                .orElseThrow();

        assertThat(receivedMessages.findById(past.id()).orElseThrow().occurredAt())
                .isEqualTo(beforeEpoch);
        assertThat(receivedMessages.findById(future.id()).orElseThrow())
                .extracting(ReceivedMessage::occurredAt, ReceivedMessage::receivedAt)
                .as("발생 시각이 수신 시각보다 미래여도 저장소는 거절하지 않는다")
                .containsExactly(farFuture, NOW);
    }

    private ReceivedMessage message(String externalRoomId, String externalMessageId) {
        return message(externalRoomId, externalMessageId, "내일 3시에 회의", 0.42f, SENT_AT);
    }

    private ReceivedMessage message(
            String externalRoomId, String externalMessageId, String body, Float relevanceScore, Instant occurredAt) {
        return ReceivedMessage.accepted(
                new ScreeningCandidate(connectionId, externalRoomId, externalMessageId, body, occurredAt, NOW),
                relevanceScore);
    }

    private IntegrationConnection connection(UUID owner) {
        return IntegrationConnection.connect(
                owner,
                "webex",
                new IntegrationIdentity("webex-user-" + UUID.randomUUID(), null, null),
                new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90)),
                NOW);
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
