package com.jaeychoi.omnime.app.api.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.AcceptedDelivery;
import com.jaeychoi.omnime.domain.integration.message.AcceptedMessage;
import com.jaeychoi.omnime.domain.integration.message.MessageScreeningQueue;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.message.RoomSpeaker;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;
import com.jaeychoi.omnime.domain.integration.message.StoreScreenedMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.ClaimRoomBundles;
import com.jaeychoi.omnime.domain.integration.message.bundle.GatherRoomMessages;
import com.jaeychoi.omnime.domain.integration.message.bundle.InMemoryRoomBundleBin;
import com.jaeychoi.omnime.domain.integration.message.bundle.RecentMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleKey;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleRules;
import com.jaeychoi.omnime.domain.integration.message.membership.VerifyRoomMembership;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;
import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchor;
import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchorKind;
import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchorRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.ScreenMessageRelevance;

/**
 * 관문이 하나로 모인 자리. 수신 경로는 저장도 판정도 하지 않으므로 <b>메시지가 DB에 닿을지를 정하는
 * 것은 이 워커뿐이다.</b>
 *
 * <p>벡터는 2차원으로 세운다 — 일정 축 (1,0), 잡담 축 (0,1). 점수가 손으로 계산되는 값이 되어 문턱이
 * 무엇을 가르는지가 테스트에 그대로 드러난다.
 */
class MessageScreeningWorkerTest {

    private static final List<Float> SCHEDULE_AXIS = List.of(1f, 0f);
    private static final List<Float> CHITCHAT_AXIS = List.of(0f, 1f);

    private static final String SCHEDULE_TEXT = "내일 3시에 회의합시다";
    private static final String CHITCHAT_TEXT = "ㅋㅋㅋㅋ 웃기다";

    private static final Instant SENT_AT = Instant.parse("2026-08-28T23:59:00Z");
    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final String WEBEX = "webex";

    private final InMemoryConnections connections = new InMemoryConnections();
    private final InMemoryReceivedMessages messages = new InMemoryReceivedMessages();
    private final StubEmbeddings embeddings = new StubEmbeddings();
    private final RecordingHandOff enqueue = new RecordingHandOff();
    private final InMemoryRoomBundleBin bin = new InMemoryRoomBundleBin();
    private final RoomBundleRules rules = new RoomBundleRules(
            Duration.ofMinutes(3),
            20,
            Duration.ofMinutes(10),
            3,
            Duration.ofDays(1),
            Duration.ofHours(1),
            Duration.ofMinutes(5));

    /** 받는 사람은 모두 지금도 방에 있다. 누가 빠지는지는 {@code StoreScreenedMessageTest}가 본다. */
    private final IntegrationFixture.StubRoomMembership membership = new IntegrationFixture.StubRoomMembership(WEBEX);

    private final UUID connectionId = connect(USER_ID);

    private final MessageScreeningWorker worker = worker(new NeverPolledQueue(), Duration.ofSeconds(1));

    /**
     * 벡터는 수신 시점에 떠 둔 것이 아니라 <b>이 자리에서 본문으로 뜬다.</b> 저장 전이라 떠 둘 곳이
     * 없기도 하고, 벡터가 필요한 것도 판정하는 이 자리뿐이다.
     */
    @Test
    void embedsTheMessageTextItselfBeforeJudgingIt() {
        worker.screen(candidate("message-1", SCHEDULE_TEXT));

        assertThat(embeddings.embedded).containsExactly(SCHEDULE_TEXT);
    }

    @Test
    void storesTheMessageWithItsScoreAndHandsItToInterpretation() {
        worker.screen(candidate("message-1", SCHEDULE_TEXT));

        assertThat(messages.saved)
                .extracting(ReceivedMessage::externalMessageId, ReceivedMessage::body, ReceivedMessage::relevanceScore)
                .containsExactly(tuple("message-1", SCHEDULE_TEXT, 1f));
        assertThat(enqueue.enqueued).containsExactly(messages.saved.getFirst().id());
    }

    /** 문턱을 못 넘긴 메시지는 <b>DB에 한 번도 닿지 않는다.</b> 저장했다 지우는 것이 아니다. */
    @Test
    void storesNothingWhenTheMessageDoesNotClearTheGate() {
        worker.screen(candidate("message-1", CHITCHAT_TEXT));

        assertThat(messages.saved).isEmpty();
        assertThat(enqueue.enqueued).isEmpty();
    }

    /**
     * 저장이 관문 뒤로 옮겨 가면서 재전송을 막는 자리도 여기가 됐다. 웹훅은 같은 메시지를 두 번 실어
     * 보내지만 저장은 한 번이고, 해석도 한 번이다.
     */
    @Test
    void storesTheSameProviderMessageOnlyOnceWhenTheWebhookRepeatsIt() {
        worker.screen(candidate("message-1", SCHEDULE_TEXT));
        worker.screen(candidate("message-1", SCHEDULE_TEXT));

        assertThat(messages.saved).hasSize(1);
        assertThat(enqueue.enqueued).hasSize(1);
    }

    /** 밴드 글은 묶지 않는다 — 읽어 온 사람 몫으로 저장하고 곧바로 요청 하나로 넘긴다. 말한 때는 글이 올라온 때다. */
    @Test
    void handsAPolledPostOnAsOneRequestWithoutBundling() {
        worker.screen(candidate("post-1", SCHEDULE_TEXT));

        assertThat(enqueue.deliveries).singleElement().satisfies(delivery -> {
            assertThat(delivery.bundleId()).isNull();
            assertThat(delivery.connectionId()).isEqualTo(connectionId);
            assertThat(delivery.messages())
                    .extracting(AcceptedMessage::text, AcceptedMessage::occurredAt, AcceptedMessage::speaker)
                    .containsExactly(tuple(SCHEDULE_TEXT, SENT_AT, null));
        });
        assertThat(bin.held(new RoomBundleKey(WEBEX, "room-1"))).isZero();
    }

    /**
     * 같은 방을 셋이 골랐다. 관문은 한 번 돌고(임베딩 한 번), 통과하면 <b>방 묶음 통</b>에 한 번 들어간다 — 아직 누구 몫으로도
     * 저장하지 않는다. 사람마다 나누는 것은 방이 조용해진 뒤 묶음 워커다.
     */
    @Test
    void screensARoomMessageOnceAndPutsItInTheRoomBundleInsteadOfStoringIt() {
        UUID second = connect(UUID.randomUUID());
        UUID third = connect(UUID.randomUUID());

        worker.screen(roomCandidate("message-1", SCHEDULE_TEXT, List.of(connectionId, second, third)));

        assertThat(embeddings.embedded).containsExactly(SCHEDULE_TEXT);
        assertThat(bin.held(new RoomBundleKey(WEBEX, "room-1"))).isEqualTo(1);
        assertThat(messages.saved).isEmpty();
        assertThat(enqueue.enqueued).isEmpty();
    }

    /**
     * 관문에서 떨어진 방 메시지는 DB에 닿지 않고 <b>방의 최근 말로만</b> 남는다 — 다음 묶음의 문맥이다. 통에는 들지 않는다.
     */
    @Test
    void remembersARejectedRoomMessageOnlyAsRecentContext() {
        worker.screen(roomCandidate("message-1", CHITCHAT_TEXT, List.of(connectionId)));

        RoomBundleKey room = new RoomBundleKey(WEBEX, "room-1");
        assertThat(messages.saved).isEmpty();
        assertThat(bin.held(room)).isZero();
        assertThat(bin.recentOf(room)).extracting(RecentMessage::text).containsExactly(CHITCHAT_TEXT);
    }

    /** 통이 가득 차면 조용해지기를 기다리지 않고 그 자리에서 나눠 준다. */
    @Test
    void deliversTheBundleRightAwayWhenItFills() {
        for (int index = 0; index < 20; index++) {
            worker.screen(roomCandidate("message-" + index, SCHEDULE_TEXT, List.of(connectionId)));
        }

        assertThat(enqueue.deliveries).singleElement().satisfies(delivery -> assertThat(delivery.messages())
                .hasSize(20));
        assertThat(messages.saved).hasSize(20);
    }

    /** 밴드 글이 관문에서 떨어지면 아무 데도 남지 않는다. 묶을 방이 없으므로 최근 말도 없다. */
    @Test
    void storesNothingForAnyRecipientWhenTheGateRejects() {
        worker.screen(candidate("message-1", CHITCHAT_TEXT));

        assertThat(embeddings.embedded).containsExactly(CHITCHAT_TEXT);
        assertThat(messages.saved).isEmpty();
        assertThat(enqueue.enqueued).isEmpty();
        assertThat(bin.recentOf(new RoomBundleKey(WEBEX, "room-1"))).isEmpty();
    }

    /** 판정기가 흔들렸다고 사용자의 일정을 버리지 않는다. 점수는 비운다 — NaN은 분포에 섞이면 안 된다. */
    @Test
    void keepsAMessageItCouldNotJudgeAndLeavesItsScoreEmpty() {
        embeddings.failure = new IllegalStateException("embedding runtime is down");

        worker.screen(candidate("message-1", SCHEDULE_TEXT));

        assertThat(messages.saved).hasSize(1);
        assertThat(messages.saved.getFirst().relevanceScore()).isNull();
        assertThat(enqueue.enqueued).hasSize(1);
    }

    /**
     * **배포는 이 서버에서 가장 자주 일어나는 "멈춤"이다.** 그때 돌던 것을 끊으면 그 메시지는 저장도
     * 해석도 되지 않은 채 사라진다 — 큐에서 이미 꺼냈으므로 다시 오지도 않는다.
     */
    @Test
    void finishesTheMessageItAlreadyPickedUpBeforeStopping() throws Exception {
        embeddings.started = new CountDownLatch(1);
        embeddings.release = new CountDownLatch(1);
        MessageScreeningWorker running = worker(new OneCandidateQueue(candidate("message-1", SCHEDULE_TEXT)));

        running.start();
        assertThat(embeddings.started.await(5, TimeUnit.SECONDS)).isTrue();
        // 멈추라는 신호가 판정 도중에 도착한다. 그 뒤에야 판정이 끝난다.
        CompletableFuture.runAsync(() -> embeddings.release.countDown());
        running.stop();

        assertThat(messages.saved).hasSize(1);
        assertThat(enqueue.enqueued).hasSize(1);
    }

    private VerifyRoomMembership membershipCheck() {
        return new VerifyRoomMembership(
                List.of(membership),
                new IntegrationFixture.InMemoryRoomMemberships(() -> NOW, Duration.ofMinutes(10)),
                new RefreshIntegrationConnection(
                        connections, new IntegrationFixture.StubOAuth(), Duration.ofMinutes(5), Clock.systemUTC()));
    }

    private MessageScreeningWorker worker(MessageScreeningQueue queue) {
        return worker(queue, Duration.ofMillis(50));
    }

    private MessageScreeningWorker worker(MessageScreeningQueue queue, Duration pollTimeout) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        StoreScreenedMessage screened = new StoreScreenedMessage(messages, connections, membershipCheck());
        return new MessageScreeningWorker(
                queue,
                screened,
                new ScreenMessageRelevance(
                        new StubAnchors(), embeddings, 0.5f, Duration.ofMinutes(5), Clock.systemUTC()),
                new GatherRoomMessages(bin, rules, clock),
                new RoomBundleWorker(
                        new ClaimRoomBundles(bin, rules, clock, 50),
                        screened,
                        enqueue,
                        TransactionOperations.withoutTransaction()),
                enqueue,
                pollTimeout,
                Duration.ofSeconds(5));
    }

    /** 한 건만 내주고 그 뒤로는 비어 있다. 루프가 실제로 도는 유일한 시험이다. */
    private static final class OneCandidateQueue implements MessageScreeningQueue {

        private final AtomicReference<ScreeningCandidate> pending;

        private OneCandidateQueue(ScreeningCandidate candidate) {
            this.pending = new AtomicReference<>(candidate);
        }

        @Override
        public void submit(ScreeningCandidate candidate) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ScreeningCandidate> poll(Duration timeout) {
            return Optional.ofNullable(pending.getAndSet(null));
        }
    }

    private ScreeningCandidate candidate(String externalMessageId, String text) {
        return candidate(externalMessageId, text, List.of(connectionId));
    }

    /** 연동 하나가 읽어 온 글(네이버 밴드 모양). 묶지 않는다. */
    private ScreeningCandidate candidate(String externalMessageId, String text, List<UUID> recipients) {
        return new ScreeningCandidate(
                recipients.getFirst(), recipients, "room-1", externalMessageId, text, SENT_AT, NOW, null);
    }

    /** 방 단위로 한 번 받은 메시지(Slack·Webex·Discord). 통과하면 방 묶음에 들어간다. */
    private ScreeningCandidate roomCandidate(String externalMessageId, String text, List<UUID> recipients) {
        return new ScreeningCandidate(
                recipients.getFirst(),
                recipients,
                "room-1",
                externalMessageId,
                text,
                SENT_AT,
                NOW,
                new RoomSpeaker(WEBEX, "author-1"));
    }

    private UUID connect(UUID userId) {
        UUID id = connections
                .save(IntegrationConnection.connect(
                        userId,
                        IntegrationFixture.TEAM_ID,
                        WEBEX,
                        new IntegrationIdentity("webex-" + userId, "a@example.com", null),
                        new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90)),
                        NOW))
                .id();
        membership.members.add(id);
        return id;
    }

    /** 이 테스트는 루프를 돌리지 않고 {@code screen} 하나를 직접 부른다. 꺼내는 자리는 볼 것이 없다. */
    private static final class NeverPolledQueue implements MessageScreeningQueue {

        @Override
        public void submit(ScreeningCandidate candidate) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ScreeningCandidate> poll(Duration timeout) {
            throw new UnsupportedOperationException();
        }
    }

    /** 유니크 제약을 흉내 낸다. 같은 {@code (connectionId, externalMessageId)}는 두 번 들어가지 않는다. */
    private static final class InMemoryReceivedMessages implements ReceivedMessageRepository {

        private final List<ReceivedMessage> saved = new ArrayList<>();

        @Override
        public Optional<ReceivedMessage> saveIfAbsent(ReceivedMessage message) {
            boolean alreadyStored = saved.stream()
                    .anyMatch(stored -> stored.connectionId().equals(message.connectionId())
                            && stored.externalMessageId().equals(message.externalMessageId()));
            if (alreadyStored) {
                return Optional.empty();
            }
            saved.add(message);
            return Optional.of(message);
        }

        @Override
        public Optional<ReceivedMessage> findById(UUID id) {
            return saved.stream().filter(message -> message.id().equals(id)).findFirst();
        }
    }

    /** 워커가 여는 것은 {@code findById} 하나다. 나머지를 부르면 그 자체가 잘못이다. */
    private static final class InMemoryConnections implements IntegrationConnectionRepository {

        private final Map<UUID, IntegrationConnection> stored = new LinkedHashMap<>();

        @Override
        public IntegrationConnection save(IntegrationConnection connection) {
            stored.put(connection.id(), connection);
            return connection;
        }

        @Override
        public Optional<IntegrationConnection> findById(UUID id) {
            return Optional.ofNullable(stored.get(id));
        }

        @Override
        public List<IntegrationConnection> findAllByUserId(UUID userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int countLiveByUserId(UUID userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<IntegrationConnection> findLiveByTeamId(UUID teamId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<IntegrationConnection> findLiveByIdAndTeamId(UUID id, UUID teamId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<IntegrationConnection> findLiveByTeamIdAndProviderKeyAndExternalAccountId(
                UUID teamId, String providerKey, String externalAccountId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<UUID> requestDisconnectByTeamId(
                UUID teamId,
                com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectReason reason,
                Instant at) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<IntegrationConnection> findDisconnectRequested(int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<IntegrationConnection> findAllSelectingRoom(String providerKey, String externalRoomId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<IntegrationConnection> findConnectedExpiringBefore(Instant threshold, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void deleteById(UUID id) {
            throw new UnsupportedOperationException();
        }
    }

    /** 일정 축과 잡담 축에 문장을 하나씩 놓는다. 앵커도 같은 두 축이라 점수가 ±1로 떨어진다. */
    private static final class StubEmbeddings implements EmbeddingGateway {

        private static final String MODEL = "stub-embedding";

        private final Map<String, List<Float>> byText =
                new HashMap<>(Map.of(SCHEDULE_TEXT, SCHEDULE_AXIS, CHITCHAT_TEXT, CHITCHAT_AXIS));
        private final List<String> embedded = new ArrayList<>();
        private RuntimeException failure;
        /** 판정을 붙잡아 두는 자리. 멈추라는 신호가 "돌고 있는 동안" 오게 만들려면 이것이 필요하다. */
        private CountDownLatch started;

        private CountDownLatch release;

        @Override
        public String model() {
            return MODEL;
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            if (started != null) {
                started.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("screening was interrupted", interrupted);
                }
            }
            if (failure != null) {
                throw failure;
            }
            return texts.stream()
                    .peek(embedded::add)
                    .map(text -> byText.getOrDefault(text, SCHEDULE_AXIS))
                    .toList();
        }
    }

    /** 앵커는 이미 채워져 있다. 채우는 경로는 {@code ScreenMessageRelevanceTest}가 본다. */
    private static final class StubAnchors implements RelevanceAnchorRepository {

        @Override
        public List<RelevanceAnchor> findActive() {
            return List.of(
                    new RelevanceAnchor(
                            UUID.randomUUID(),
                            RelevanceAnchorKind.SCHEDULE,
                            "내일 3시 회의",
                            SCHEDULE_AXIS,
                            StubEmbeddings.MODEL),
                    new RelevanceAnchor(
                            UUID.randomUUID(),
                            RelevanceAnchorKind.CHITCHAT,
                            "ㅋㅋㅋ",
                            CHITCHAT_AXIS,
                            StubEmbeddings.MODEL));
        }

        @Override
        public void saveEmbedding(UUID anchorId, List<Float> embedding, String model) {
            throw new UnsupportedOperationException();
        }
    }

    /**
     * 해석 대기열까지 진짜로 세우려면 {@code InterpretationJobRepository} 열다섯 메서드를 흉내 내야
     * 하는데, 이 테스트가 묻는 것은 "넘겼는가"까지다. 잡을 만드는 규칙은 그쪽 테스트가 지킨다.
     */
    private static final class RecordingHandOff extends RoomPostHandOff {

        private final List<AcceptedDelivery> deliveries = new ArrayList<>();
        private final List<UUID> enqueued = new ArrayList<>();

        private RecordingHandOff() {
            super(null);
        }

        @Override
        void handOff(AcceptedDelivery delivery) {
            deliveries.add(delivery);
            delivery.messages().forEach(message -> enqueued.add(message.messageId()));
        }
    }
}
