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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectReason;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 수신 저장소가 마이그레이션이 만든 스키마와 맞물리는지 실제 Postgres에 걸어 확인한다 — 재전송을
 * 유니크 제약이 막는지, 구독 비밀값이 평문으로 남지 않는지, 로그인 토큰 없이 도착한 이벤트가 그 방을
 * 고른 사람을 찾을 수 있는지.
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
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private IntegrationConnectionJpaRepository connectionJpaRepository;

    @Autowired
    private MessageSubscriptionJpaRepository subscriptionJpaRepository;

    @Autowired
    private ReceivedMessageJpaRepository receivedMessageJpaRepository;

    @Autowired
    private IntegrationRoomJpaRepository roomJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private IntegrationConnectionRepository connections;
    private MessageSubscriptionRepository subscriptions;
    private ReceivedMessageRepository receivedMessages;
    private IntegrationRoomRepository rooms;
    private TransactionTemplate transactions;
    private UUID userId;

    /** 롤백이 없어 테이블이 테스트 사이에 남는다. 외부 id는 테스트마다 새로 만들어 서로 섞이지 않게 한다. */
    private String account;

    private String hook;

    @BeforeEach
    void setUp() {
        connections = new JpaIntegrationConnectionRepository(connectionJpaRepository);
        subscriptions = new JpaMessageSubscriptionRepository(subscriptionJpaRepository);
        receivedMessages = new JpaReceivedMessageRepository(receivedMessageJpaRepository);
        transactions = new TransactionTemplate(transactionManager);
        rooms = new JpaIntegrationRoomRepository(roomJpaRepository, transactions);
        userId = insertUser();
        TeamRows.active(jdbc, IntegrationFixture.TEAM_ID);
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
        IntegrationConnection theirs = connections.save(IntegrationConnection.connect(
                insertUser(),
                UUID.randomUUID(),
                "webex",
                new IntegrationIdentity(account, null, null),
                new IntegrationTokens("access-2", "refresh-2", Duration.ofDays(14), Duration.ofDays(90)),
                NOW));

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

    /**
     * 웹훅 요청에는 로그인 토큰이 없다. 받을 사람은 방에서 찾는다 — 그 방을 고른 연동 전부, 연결한 순서대로.
     * 같은 방 id라도 다른 제공자의 연동은 아니고, 방을 고르지 않은 연동도 아니다.
     */
    @Test
    void findsEveryConnectionThatSelectedTheRoomInConnectionOrder() {
        String room = "room-" + UUID.randomUUID();
        IntegrationConnection first = connections.save(connection(account));
        IntegrationConnection second =
                connections.save(connectionAt(insertUser(), "second-" + account, "webex", NOW.plusSeconds(60)));
        IntegrationConnection otherProvider =
                connections.save(connectionAt(insertUser(), "slack-" + account, "slack", NOW));
        IntegrationConnection otherRoom = connections.save(connection(insertUser(), "third-" + account));
        rooms.replaceAll(second.id(), List.of(new IntegrationRoom(room, "Sprint 0")));
        rooms.replaceAll(first.id(), List.of(new IntegrationRoom(room, "Sprint 0")));
        rooms.replaceAll(otherProvider.id(), List.of(new IntegrationRoom(room, "Sprint 0")));
        rooms.replaceAll(otherRoom.id(), List.of(new IntegrationRoom("elsewhere-" + room, "Other")));

        assertThat(connections.findAllSelectingRoom("webex", room))
                .extracting(IntegrationConnection::id)
                .containsExactly(first.id(), second.id());
        assertThat(connections.findAllSelectingRoom("webex", "nobody-" + room)).isEmpty();
    }

    /**
     * 받는 연동만 — 해제를 기다리는 줄과 진행 중이 아닌 모임(삭제 대기·끝남·없어짐)의 연동은 빠진다. 모임을 되살리면 저절로 다시 받는다
     * (멈춤을 따로 적지 않는다).
     */
    @Test
    void receivesOnlyForLiveConnectionsOfActiveTeams() {
        String room = "room-" + UUID.randomUUID();
        UUID pausedTeam = TeamRows.put(jdbc, UUID.randomUUID(), "PENDING_DELETE");
        UUID endedTeam = TeamRows.put(jdbc, UUID.randomUUID(), "ARCHIVED");
        IntegrationConnection live = connections.save(connection(account));
        IntegrationConnection paused = connections.save(inTeam(pausedTeam, "paused-" + account));
        IntegrationConnection ended = connections.save(inTeam(endedTeam, "ended-" + account));
        IntegrationConnection orphan = connections.save(inTeam(UUID.randomUUID(), "orphan-" + account));
        IntegrationConnection leaving =
                connections.save(inTeam(TeamRows.active(jdbc, UUID.randomUUID()), "leaving-" + account));
        for (IntegrationConnection each : List.of(live, paused, ended, orphan, leaving)) {
            rooms.replaceAll(each.id(), List.of(new IntegrationRoom(room, "Sprint 0")));
        }
        connections.requestDisconnectByTeamId(leaving.teamId(), IntegrationDisconnectReason.OWNER_CHANGED, NOW);

        assertThat(connections.findAllSelectingRoom("webex", room))
                .extracting(IntegrationConnection::id)
                .containsExactly(live.id());

        TeamRows.active(jdbc, pausedTeam);
        assertThat(connections.findAllSelectingRoom("webex", room))
                .extracting(IntegrationConnection::id)
                .containsExactlyInAnyOrder(live.id(), paused.id());
    }

    /**
     * 한 모임에 같은 계정은 하나지만, 해제를 기다리는 줄은 고유에서 빠진다 — 새 모임장이 같은 계정을 곧바로 다시 붙일 수 있어야 한다.
     * 다른 모임에는 같은 계정을 따로 붙일 수 있다(규칙 R3).
     */
    @Test
    void oneLiveConnectionPerTeamAndAccount() {
        connections.save(connection(account));

        assertThatThrownBy(() -> connections.save(connection(account)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(connections.save(inTeam(TeamRows.active(jdbc, UUID.randomUUID()), account)))
                .isNotNull();

        connections.requestDisconnectByTeamId(IntegrationFixture.TEAM_ID, IntegrationDisconnectReason.TEAM_ENDED, NOW);
        IntegrationConnection again = connections.save(connection(account));

        assertThat(connections.findLiveByTeamId(IntegrationFixture.TEAM_ID))
                .extracting(IntegrationConnection::id)
                .containsExactly(again.id());
        assertThat(connections.countLiveByUserId(userId)).isEqualTo(2);
        assertThat(connections.findDisconnectRequested(10))
                .extracting(IntegrationConnection::disconnectReason)
                .containsExactly(IntegrationDisconnectReason.TEAM_ENDED);
    }

    private IntegrationConnection inTeam(UUID teamId, String externalAccountId) {
        return IntegrationConnection.connect(
                userId,
                teamId,
                "webex",
                new IntegrationIdentity(externalAccountId, null, null),
                new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90)),
                NOW);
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
        return connectionAt(owner, externalAccountId, "webex", NOW);
    }

    private IntegrationConnection connectionAt(
            UUID owner, String externalAccountId, String providerKey, Instant connectedAt) {
        return IntegrationConnection.connect(
                owner,
                IntegrationFixture.TEAM_ID,
                providerKey,
                new IntegrationIdentity(externalAccountId, "a@example.com", null),
                new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90)),
                connectedAt);
    }

    private static ReceivedMessage message(UUID connectionId, String externalRoomId, String externalMessageId) {
        return message(connectionId, externalRoomId, externalMessageId, 0.42f);
    }

    private static ReceivedMessage message(
            UUID connectionId, String externalRoomId, String externalMessageId, Float relevanceScore) {
        return ReceivedMessage.accepted(
                new ScreeningCandidate(
                        connectionId,
                        List.of(connectionId),
                        externalRoomId,
                        externalMessageId,
                        "내일 3시에 회의",
                        SENT_AT,
                        NOW,
                        null),
                connectionId,
                relevanceScore);
    }

    private String storedSecret(UUID id) {
        byte[] stored = transactions.execute(status -> (byte[]) entityManager
                .createNativeQuery("SELECT secret_enc FROM integration_message_subscriptions WHERE id = :id")
                .setParameter("id", id)
                .getSingleResult());
        return new String(stored, StandardCharsets.UTF_8);
    }

    @Autowired
    private JdbcTemplate jdbc;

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
}
