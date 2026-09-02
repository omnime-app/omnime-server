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
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 방 선택 저장의 경계. 저장이 "지우고 다시 넣기"라서 <b>빈 목록·중복·실패했을 때 남는 것</b>이 전부
 * 경계다. 지우는 범위가 한 칸만 넓어도 남의 연동에서 고른 방이 사라지고, 실패했을 때 롤백이 없으면
 * 사용자는 고른 방을 전부 잃는다.
 *
 * <p>{@link IntegrationPersistenceTest}가 이미 보는 것(연동과 함께 삭제, 같은 방을 다시 고르기)은
 * 다시 쓰지 않는다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). {@code replaceAll}은 스스로
 * {@link TransactionTemplate}으로 트랜잭션을 여는데, 감싸는 트랜잭션이 있으면 거기에 합류해 버려서
 * "실패하면 되돌아간다"를 확인할 수 없다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class IntegrationRoomBoundaryTest {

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
    private IntegrationRoomJpaRepository roomJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private IntegrationConnectionRepository connections;
    private IntegrationRoomRepository rooms;
    private TransactionTemplate transactions;
    private UUID connectionId;

    @BeforeEach
    void setUp() {
        transactions = new TransactionTemplate(transactionManager);
        connections = new JpaIntegrationConnectionRepository(connectionJpaRepository, new ReversingCipher());
        rooms = new JpaIntegrationRoomRepository(roomJpaRepository, transactions);
        connectionId = connections.save(connection(insertUser())).id();
    }

    /**
     * 빈 목록은 "고른 방이 없다"는 뜻이고 저장할 것이 없다는 뜻이 아니다. 빈 목록에서 일찍 빠져나가면
     * 사용자가 전부 해제한 뒤에도 예전 선택이 그대로 남아 그 방의 메시지를 계속 가져간다.
     */
    @Test
    void clearsEveryRoomWhenTheSelectionIsEmpty() {
        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-1", "Sprint 0")));

        rooms.replaceAll(connectionId, List.of());

        assertThat(rooms.findAllByConnectionId(connectionId)).isEmpty();
    }

    /** 아무것도 고르지 않은 연동을 다시 비우는 것은 아무 일도 아니다. 여기서 터지면 첫 진입이 막힌다. */
    @Test
    void acceptsAnEmptySelectionForAConnectionThatNeverChoseARoom() {
        rooms.replaceAll(connectionId, List.of());

        assertThat(rooms.findAllByConnectionId(connectionId)).isEmpty();
    }

    /**
     * 지우는 범위는 이 연동뿐이다. 같은 사용자가 워크스페이스를 둘 연동해 두었을 때 한쪽에서 방을
     * 고치는 것이 다른 쪽 선택을 지우면, 사용자는 건드리지도 않은 연동에서 메시지가 끊긴다.
     */
    @Test
    void doesNotTouchAnotherConnectionsRooms() {
        UUID other = connections.save(connection(insertUser())).id();
        rooms.replaceAll(other, List.of(new IntegrationRoom("room-1", "남의 방")));

        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-1", "내 방")));

        assertThat(rooms.findAllByConnectionId(other)).containsExactly(new IntegrationRoom("room-1", "남의 방"));
    }

    /**
     * 한 번의 호출 안에 같은 방이 두 번 들어오는 경우. 앞에서 지우고 넣으므로 <b>이전 상태와는</b>
     * 부딪히지 않지만 유니크 제약은 같은 호출 안의 둘도 막는다. 목록을 만드는 쪽에서 중복을 걸러야
     * 한다는 계약이 여기서만 드러난다.
     */
    @Test
    void rejectsTheSameRoomChosenTwiceInOneCall() {
        assertThatThrownBy(() -> rooms.replaceAll(
                        connectionId,
                        List.of(new IntegrationRoom("room-1", "Sprint 0"), new IntegrationRoom("room-1", "Sprint 1"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * 거절된 교체는 이전 선택을 남겨야 한다. 삭제와 삽입이 한 트랜잭션이 아니면 삭제만 반영된 채로
     * 끝나고, 사용자는 방을 하나 잘못 고른 대가로 <b>고른 방 전부</b>를 잃는다.
     */
    @Test
    void keepsThePreviousSelectionWhenTheReplacementIsRejected() {
        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-9", "지키던 방")));

        assertThatThrownBy(() -> rooms.replaceAll(
                        connectionId,
                        List.of(new IntegrationRoom("room-1", "Sprint 0"), new IntegrationRoom("room-1", "Sprint 1"))))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(rooms.findAllByConnectionId(connectionId))
                .as("실패한 교체는 지운 것까지 되돌려야 한다")
                .containsExactly(new IntegrationRoom("room-9", "지키던 방"));
    }

    /**
     * 유니크 제약은 대소문자를 구분한다. 제공자가 방 id의 표기를 바꿔 주면 같은 방이 두 줄이 되고,
     * 그 방의 메시지는 통과 판정을 두 번 받는다.
     */
    @Test
    void keepsTwoRoomsWhoseExternalIdsDifferOnlyInCase() {
        rooms.replaceAll(
                connectionId, List.of(new IntegrationRoom("ROOM-1", "대문자"), new IntegrationRoom("room-1", "소문자")));

        assertThat(rooms.findAllByConnectionId(connectionId)).hasSize(2);
    }

    /** 공백 하나도 다른 방을 만든다. {@code VARCHAR} 비교는 짧은 쪽을 공백으로 채워 맞추지 않는다. */
    @Test
    void keepsTwoRoomsWhoseExternalIdsDifferOnlyByATrailingSpace() {
        rooms.replaceAll(
                connectionId, List.of(new IntegrationRoom("room-1", "공백 없음"), new IntegrationRoom("room-1 ", "공백 있음")));

        assertThat(rooms.findAllByConnectionId(connectionId))
                .extracting(IntegrationRoom::externalId)
                .containsExactlyInAnyOrder("room-1", "room-1 ");
    }

    /**
     * 길이는 제공자가 정한다는 것이 이 테이블의 계약이다. id는 {@code VARCHAR(255)}까지고 이름은
     * {@code TEXT}라 상한이 없다 — 우리가 상한을 정하면 제목이 긴 방을 고르는 순간 저장이 실패하고
     * 사용자는 왜 그 방만 안 되는지 알 수 없다.
     */
    @Test
    void storesAnIdAtTheColumnLimitAndAnUnboundedName() {
        String idAtLimit = "r".repeat(255);
        String longName = "가".repeat(10_000);

        rooms.replaceAll(connectionId, List.of(new IntegrationRoom(idAtLimit, longName)));

        assertThat(rooms.findAllByConnectionId(connectionId)).containsExactly(new IntegrationRoom(idAtLimit, longName));
    }

    /**
     * 목록 순서는 이름 오름차순인데, 그 "오름차순"을 정하는 것은 Java가 아니라 <b>DB의 collation</b>이다.
     * {@code String.compareTo}는 대문자를 전부 앞으로 몰지만 사용자가 기대하는 것은 사전 순이다 —
     * 정렬을 애플리케이션으로 옮기거나 DB 로케일이 바뀌면 목록이 통째로 다르게 보인다.
     */
    @Test
    void ordersRoomsByTheDatabaseCollationNotByJavaStringOrder() {
        rooms.replaceAll(
                connectionId,
                List.of(
                        new IntegrationRoom("room-z", "Zebra"),
                        new IntegrationRoom("room-a", "apple"),
                        new IntegrationRoom("room-b", "Banana")));

        assertThat(rooms.findAllByConnectionId(connectionId))
                .extracting(IntegrationRoom::name)
                .as("대문자를 앞으로 몰지 않는다 — Java 순서라면 Banana, Zebra, apple이 된다")
                .containsExactly("apple", "Banana", "Zebra");
    }

    /**
     * 이름은 유일하지 않다. 제공자 쪽에 같은 이름의 방이 둘 있으면 정렬이 비기고 순서를 정할 두 번째
     * 기준이 없다 — 목록에서 어느 쪽이 위로 갈지는 이 질의가 약속하지 않는다. 둘 다 남는다는 것만 참이다.
     */
    @Test
    void keepsTwoRoomsThatShareAName() {
        rooms.replaceAll(
                connectionId, List.of(new IntegrationRoom("room-1", "잡담"), new IntegrationRoom("room-2", "잡담")));

        assertThat(rooms.findAllByConnectionId(connectionId))
                .extracting(IntegrationRoom::externalId)
                .containsExactlyInAnyOrder("room-1", "room-2");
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
