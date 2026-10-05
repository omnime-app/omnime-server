package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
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
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.poll.PollResult;
import com.jaeychoi.omnime.domain.integration.poll.PollTarget;
import com.jaeychoi.omnime.domain.integration.poll.PolledMessage;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 주기적으로 읽는 방의 저장소를 실제 Postgres에 건다 — 고른 방만 집히는지, 여러 서버가 동시에 집어도 한 방을
 * 둘이 갖지 않는지, 읽은 결과가 한 번에 적히는지, 뺀 방의 흔적이 함께 사라지는지.
 *
 * <p>집기가 다른 트랜잭션의 잠금을 건너뛰는지 보려면 시험 자체가 트랜잭션 밖에 있어야 한다. 그래서 되돌리지
 * 않고 끝날 때 손으로 지운다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcPolledRoomsTest {

    private static final Instant NOW = Instant.parse("2026-09-26T00:00:00Z");
    private static final String BAND = "naver-band";
    private static final List<String> POLLED = List.of(BAND);

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private IntegrationConnectionJpaRepository connectionJpaRepository;

    @Autowired
    private IntegrationRoomJpaRepository roomJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataCipher cipher;

    private JdbcPolledRooms polled;
    private JpaIntegrationConnectionRepository connections;
    private JpaIntegrationRoomRepository rooms;
    private UUID userId;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        polled = new JdbcPolledRooms(new NamedParameterJdbcTemplate(jdbc), transactions, cipher);
        connections = new JpaIntegrationConnectionRepository(connectionJpaRepository);
        rooms = new JpaIntegrationRoomRepository(roomJpaRepository, transactions);
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "밴드-" + userId);
        TeamRows.active(jdbc, IntegrationFixture.TEAM_ID);
    }

    /** 연동 행이 지워지면 차례·지문·상자가 따라 지워진다(외래 키). 사용자를 지우면 연동이 따라간다. */
    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    void claimsTheChosenRoomsOfConnectedPolledProvidersOnly() {
        UUID band = connect(BAND, "band-user", "b1", "b2");
        connect("webex", "webex-user", "w1");

        List<PollTarget> claimed = polled.claimDue(POLLED, NOW, NOW.plus(Duration.ofMinutes(5)), 10);

        assertThat(claimed).extracting(PollTarget::externalRoomId).containsExactlyInAnyOrder("b1", "b2");
        assertThat(claimed).allSatisfy(target -> {
            assertThat(target.connectionId()).isEqualTo(band);
            assertThat(target.userId()).isEqualTo(userId);
            assertThat(target.providerKey()).isEqualTo(BAND);
            assertThat(target.isFirstSight()).isTrue();
        });
        assertThat(polled.claimDue(POLLED, NOW, NOW.plus(Duration.ofMinutes(5)), 10))
                .as("already claimed")
                .isEmpty();
        assertThat(polled.claimDue(POLLED, NOW.plus(Duration.ofMinutes(6)), NOW.plus(Duration.ofMinutes(11)), 10))
                .as("the claim of a server that died runs out")
                .hasSize(2);
    }

    /** 삭제 대기 모임의 밴드는 읽지 않는다. 되살리면 다시 읽는다. 해제를 기다리는 연동도 읽지 않는다. */
    @Test
    void skipsBandsOfPausedTeamsAndConnectionsAwaitingDisconnect() {
        connect(BAND, "band-user", "b1");
        TeamRows.put(jdbc, IntegrationFixture.TEAM_ID, "PENDING_DELETE");

        assertThat(polled.claimDue(POLLED, NOW, NOW.plus(Duration.ofMinutes(5)), 10))
                .isEmpty();

        TeamRows.active(jdbc, IntegrationFixture.TEAM_ID);
        connections.requestDisconnectByTeamId(
                IntegrationFixture.TEAM_ID,
                com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectReason.OWNER_CHANGED,
                NOW);

        assertThat(polled.claimDue(POLLED, NOW, NOW.plus(Duration.ofMinutes(5)), 10))
                .isEmpty();
    }

    /** 여러 서버가 동시에 집어도 한 방은 한 곳에만 간다. 잠긴 행은 기다리지 않고 건너뛴다. */
    @Test
    void neverHandsTheSameRoomToTwoConcurrentClaims() throws Exception {
        connect(BAND, "band-user", "b1", "b2", "b3", "b4", "b5");
        int workers = 8;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        try {
            List<Callable<List<PollTarget>>> claims = new ArrayList<>();
            for (int i = 0; i < workers; i++) {
                claims.add(() -> {
                    start.await();
                    return polled.claimDue(POLLED, NOW, NOW.plus(Duration.ofMinutes(5)), 1);
                });
            }
            List<Future<List<PollTarget>>> futures =
                    claims.stream().map(pool::submit).toList();
            start.countDown();
            List<String> won = new ArrayList<>();
            for (Future<List<PollTarget>> future : futures) {
                future.get().forEach(target -> won.add(target.externalRoomId()));
            }
            assertThat(won).doesNotHaveDuplicates();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void skipsConnectionsWaitingForReconsent() {
        UUID band = connect(BAND, "band-user", "b1");
        connections.save(connections.findById(band).orElseThrow().needingReconsent());

        assertThat(polled.claimDue(POLLED, NOW, NOW.plus(Duration.ofMinutes(5)), 10))
                .isEmpty();
    }

    /** 차례·지문·보낼 글이 한 번에 적히고, 상자의 본문은 잠겨 있다. 같은 판을 다시 적어도 한 줄이다. */
    @Test
    void recordsAPollInOneGoAndSealsTheBody() {
        UUID band = connect(BAND, "band-user", "b1");
        polled.claimDue(POLLED, NOW, NOW.plus(Duration.ofMinutes(5)), 10);
        PollResult result =
                result(band, "b1", NOW, Map.of("p1", "f".repeat(64)), message(band, "b1", "p1#0123456789abcdef"));

        polled.recordPoll(result);
        polled.recordPoll(new PollResult(
                band,
                "b1",
                NOW,
                NOW.plus(Duration.ofHours(2)),
                result.fingerprints(),
                List.of(message(band, "b1", "p1#0123456789abcdef"))));

        assertThat(polled.fingerprints(band, "b1")).containsEntry("p1", "f".repeat(64));
        assertThat(polled.pending(10)).singleElement().satisfies(message -> assertThat(message.text())
                .isEqualTo("10월 10일 운동회로 바뀌었어요"));
        byte[] stored = jdbc.queryForObject("SELECT body_enc FROM integration_poll_outbox", byte[].class);
        assertThat(new String(stored, StandardCharsets.UTF_8)).doesNotContain("운동회");
        assertThat(polled.claimDue(POLLED, NOW.plus(Duration.ofHours(1)), NOW.plus(Duration.ofHours(1)), 10))
                .as("next turn is two hours later")
                .isEmpty();
        assertThat(polled.claimDue(POLLED, NOW.plus(Duration.ofHours(2)), NOW.plus(Duration.ofHours(3)), 10))
                .singleElement()
                .satisfies(target -> assertThat(target.lastPolledAt()).isEqualTo(NOW));
    }

    /** 읽는 사이에 사용자가 방을 뺐다. 뺀 방의 글은 싣지 않는다 — 결과를 버린다. */
    @Test
    void dropsTheResultOfARoomTheUserRemovedWhileItWasBeingRead() {
        UUID band = connect(BAND, "band-user", "b1");
        polled.claimDue(POLLED, NOW, NOW.plus(Duration.ofMinutes(5)), 10);
        polled.retainOnly(band, List.of());

        polled.recordPoll(result(band, "b1", NOW, Map.of("p1", "f".repeat(64)), message(band, "b1", "p1#1")));

        assertThat(polled.pending(10)).isEmpty();
        assertThat(polled.fingerprints(band, "b1")).isEmpty();
    }

    /** 뺀 방의 차례·지문·보내지 않은 글이 함께 사라진다. 남긴 방은 그대로다. */
    @Test
    void forgetsEverythingAboutRoomsThatAreNoLongerChosen() {
        UUID band = connect(BAND, "band-user", "b1", "b2");
        polled.claimDue(POLLED, NOW, NOW.plus(Duration.ofMinutes(5)), 10);
        polled.recordPoll(result(band, "b1", NOW, Map.of("p1", "a".repeat(64)), message(band, "b1", "p1#1")));
        polled.recordPoll(result(band, "b2", NOW, Map.of("p2", "b".repeat(64)), message(band, "b2", "p2#2")));

        polled.retainOnly(band, List.of("b1"));

        assertThat(polled.fingerprints(band, "b2")).isEmpty();
        assertThat(polled.fingerprints(band, "b1")).containsOnlyKeys("p1");
        assertThat(polled.pending(10)).extracting(PolledMessage::externalRoomId).containsExactly("b1");
    }

    @Test
    void pushesTheNextTurnBackOnFailureAndReleasesTheClaim() {
        UUID band = connect(BAND, "band-user", "b1");
        polled.claimDue(POLLED, NOW, NOW.plus(Duration.ofMinutes(5)), 10);

        polled.recordFailure(band, "b1", 1, NOW.plus(Duration.ofHours(4)));

        assertThat(polled.claimDue(POLLED, NOW.plus(Duration.ofHours(3)), NOW.plus(Duration.ofHours(3)), 10))
                .isEmpty();
        assertThat(polled.claimDue(POLLED, NOW.plus(Duration.ofHours(4)), NOW.plus(Duration.ofHours(5)), 10))
                .singleElement()
                .satisfies(target -> assertThat(target.failures()).isEqualTo(1));
    }

    @Test
    void deletesDispatchedMessagesAndPrunesOldFingerprints() {
        UUID band = connect(BAND, "band-user", "b1");
        polled.claimDue(POLLED, NOW, NOW.plus(Duration.ofMinutes(5)), 10);
        polled.recordPoll(result(band, "b1", NOW, Map.of("p1", "a".repeat(64)), message(band, "b1", "p1#1")));

        polled.delete(polled.pending(10).stream().map(PolledMessage::id).toList());
        int pruned = polled.forgetSeenBefore(NOW.plusSeconds(1));

        assertThat(polled.pending(10)).isEmpty();
        assertThat(pruned).isEqualTo(1);
        assertThat(polled.fingerprints(band, "b1")).isEmpty();
    }

    private UUID connect(String providerKey, String externalAccountId, String... roomIds) {
        IntegrationConnection connection = connections.save(IntegrationConnection.connect(
                userId,
                IntegrationFixture.TEAM_ID,
                providerKey,
                new IntegrationIdentity(externalAccountId + "-" + userId, null, null),
                new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(3650), null),
                NOW));
        rooms.replaceAll(
                connection.id(),
                Set.of(roomIds).stream()
                        .map(id -> new IntegrationRoom(id, "방 " + id))
                        .toList());
        return connection.id();
    }

    private static PollResult result(
            UUID connectionId,
            String roomId,
            Instant polledAt,
            Map<String, String> fingerprints,
            PolledMessage message) {
        return new PollResult(
                connectionId, roomId, polledAt, polledAt.plus(Duration.ofHours(2)), fingerprints, List.of(message));
    }

    private static PolledMessage message(UUID connectionId, String roomId, String externalMessageId) {
        return new PolledMessage(
                UUID.randomUUID(),
                connectionId,
                roomId,
                externalMessageId,
                "10월 10일 운동회로 바뀌었어요",
                NOW.minus(Duration.ofDays(3)),
                NOW);
    }
}
