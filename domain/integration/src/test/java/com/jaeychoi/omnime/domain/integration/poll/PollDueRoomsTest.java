package com.jaeychoi.omnime.domain.integration.poll;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;

/**
 * 주기적으로 읽는 방의 계약. 무엇을 새 글로 보는지, 언제 멈추는지, 실패하면 언제 다시 부르는지, 그리고
 * 어디서 죽어도 제공자를 필요 이상으로 부르지 않고 같은 글을 두 번 싣지 않는지를 고정한다.
 */
class PollDueRoomsTest {

    private static final Instant START = Instant.parse("2026-09-26T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final String BAND = "naver-band";
    private static final String ROOM = "band-1";
    private static final Duration INTERVAL = Duration.ofHours(2);

    private final TickingClock clock = new TickingClock(START);
    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final InMemoryPolledRooms rooms = new InMemoryPolledRooms();
    private final ScriptedReader reader = new ScriptedReader();
    private final PollDueRooms poll = new PollDueRooms(
            List.of(reader),
            rooms,
            connections,
            new RefreshIntegrationConnection(
                    connections, new IntegrationFixture.StubOAuth(), Duration.ofMinutes(5), clock),
            userId -> INTERVAL,
            new PollDueRooms.Settings(50, Duration.ofMinutes(5), 3, 3, Duration.ofHours(6)),
            clock);

    private UUID connectionId;

    @BeforeEach
    void connectAndChooseABand() {
        IntegrationConnection connection = IntegrationConnection.connect(
                USER_ID, IntegrationFixture.TEAM_ID, BAND, identity(), tokens("access-1", "refresh-1"), START);
        connectionId = connections.save(connection).id();
        rooms.track(connectionId, USER_ID, BAND, ROOM);
    }

    /** 연결하기 전의 글은 가져오지 않는다. 처음 본 방은 지문만 적고 다음 차례를 잡는다. */
    @Test
    void recordsOnlyFingerprintsTheFirstTimeItSeesARoom() {
        reader.pages(page(post("p1", "10월 3일 운동회"), post("p2", "준비물 안내")));

        assertThat(poll.pollDue()).isEqualTo(1);

        assertThat(rooms.outbox).isEmpty();
        assertThat(rooms.fingerprints(connectionId, ROOM)).containsOnlyKeys("p1", "p2");
        assertThat(state().nextPollAt).isEqualTo(START.plus(INTERVAL));
    }

    /**
     * 처음 본 방도 한 쪽만 읽는다. 그 아래 옛 글은 고쳐지면 목록 맨 위로 올라와 그때 새 글로 보인다 — 연결하는
     * 순간 방의 글 전부를 넘겨 가며 부르지 않는다.
     */
    @Test
    void readsOnlyTheFirstPageOfARoomItHasNotSeen() {
        reader.pages(page("next-1", post("p1", "a")), page(post("p0", "b")));

        poll.pollDue();

        assertThat(reader.calls).hasSize(1);
    }

    @Test
    void fetchesNewPostsAndEditedPostsButNotUnchangedOnes() {
        reader.pages(page(post("p1", "10월 3일 운동회"), post("p2", "준비물 안내")));
        poll.pollDue();

        clock.advance(INTERVAL);
        reader.pages(page(post("p1", "10월 10일 운동회로 바뀌었어요"), post("p3", "상담 주간 안내"), post("p2", "준비물 안내")));
        poll.pollDue();

        assertThat(rooms.outbox.values())
                .extracting(PolledMessage::text)
                .containsExactly("10월 10일 운동회로 바뀌었어요", "상담 주간 안내");
        assertThat(rooms.outbox.values())
                .extracting(PolledMessage::externalMessageId)
                .allSatisfy(id -> assertThat(id).matches("p[13]#[0-9a-f]{16}"));
    }

    /** 고친 글은 같은 글 id로 오지만 판이 다르다. 외부 id가 글 id만이면 수신 저장의 유니크가 고친 판을 튕긴다. */
    @Test
    void givesEachVersionOfAPostItsOwnMessageId() {
        reader.pages(page(post("p9", "첫 판")));
        poll.pollDue();
        clock.advance(INTERVAL);
        reader.pages(page(post("p1", "새 글")));
        poll.pollDue();
        clock.advance(INTERVAL);
        reader.pages(page(post("p1", "고친 판")));
        poll.pollDue();

        assertThat(rooms.outbox.values())
                .extracting(PolledMessage::externalMessageId)
                .doesNotHaveDuplicates()
                .allSatisfy(id -> assertThat(id).startsWith("p1#"));
    }

    @Test
    void doesNotCallTheProviderBeforeTheRoomIsDue() {
        reader.pages(page(post("p1", "a")));
        poll.pollDue();

        clock.advance(INTERVAL.minusMinutes(1));

        assertThat(poll.pollDue()).isZero();
        assertThat(reader.calls).hasSize(1);
    }

    /** 목록이 고친 순이라 바뀌지 않은 글이 이어지면 그 아래는 볼 것이 없다. 다음 쪽을 부르지 않는다. */
    @Test
    void stopsReadingWhenUnchangedPostsRunOn() {
        reader.pages(page(post("p1", "a"), post("p2", "b"), post("p3", "c")));
        poll.pollDue();
        clock.advance(INTERVAL);
        reader.pages(page("next-1", post("p1", "a"), post("p2", "b"), post("p3", "c")), page(post("p0", "z")));

        poll.pollDue();

        assertThat(reader.calls).hasSize(2);
        assertThat(rooms.outbox).isEmpty();
    }

    /** 새 글이 한 쪽을 넘게 몰렸으면 다음 쪽까지 읽는다. 다만 쪽 수 상한에서 멈춘다. */
    @Test
    void followsPagesWhilePostsKeepChangingUpToTheLimit() {
        reader.pages(page(post("p0", "old")));
        poll.pollDue();
        clock.advance(INTERVAL);
        reader.pages(
                page("c1", post("p1", "a")),
                page("c2", post("p2", "b")),
                page("c3", post("p3", "c")),
                page(post("p4", "d")));

        poll.pollDue();

        assertThat(reader.calls).containsExactly(null, null, "c1", "c2");
        assertThat(rooms.outbox).hasSize(3);
    }

    /** 사진만 올린 글은 읽을 글자가 없다. 싣지 않지만 지문은 적어 둔다. */
    @Test
    void remembersButDoesNotFetchPostsWithoutText() {
        reader.pages(page(post("p0", "old")));
        poll.pollDue();
        clock.advance(INTERVAL);
        reader.pages(page(post("p1", "  "), post("p0", "old")));

        poll.pollDue();

        assertThat(rooms.outbox).isEmpty();
        assertThat(rooms.fingerprints(connectionId, ROOM)).containsKey("p1");
    }

    /** 수신 저장의 발생 시각은 비울 수 없다. 올린 시각이 빠진 글은 읽은 때로 적는다. */
    @Test
    void usesTheFetchTimeWhenThePostCarriesNoCreationTime() {
        reader.pages(page(post("p0", "old")));
        poll.pollDue();
        clock.advance(INTERVAL);
        reader.pages(page(new PolledPost("p1", "시각 없는 글", null)));

        poll.pollDue();

        assertThat(rooms.outbox.values()).extracting(PolledMessage::occurredAt).containsExactly(clock.instant());
    }

    /** 호출 한도는 곧바로 다시 불러도 같은 답이다. 실패가 이어질수록 두 배씩 미루되 여섯 시간을 넘지 않는다. */
    @Test
    void backsOffWhenTheProviderThrottlesAndCapsTheDelay() {
        reader.failWith(new RoomPostsThrottledException("1003"));
        poll.pollDue();
        assertThat(state().failures).isEqualTo(1);
        assertThat(state().nextPollAt).isEqualTo(START.plus(Duration.ofHours(4)));

        clock.advance(Duration.ofHours(4));
        reader.failWith(new RoomPostsThrottledException("1003"));
        poll.pollDue();
        assertThat(state().failures).isEqualTo(2);
        assertThat(state().nextPollAt).isEqualTo(clock.instant().plus(Duration.ofHours(6)));
    }

    @Test
    void resetsTheFailureCountOnceAReadSucceeds() {
        reader.failWith(new RoomPostsUnavailableException("timeout"));
        poll.pollDue();
        clock.advance(Duration.ofHours(4));
        reader.pages(page(post("p1", "a")));

        poll.pollDue();

        assertThat(state().failures).isZero();
        assertThat(state().nextPollAt).isEqualTo(clock.instant().plus(INTERVAL));
    }

    /** 토큰이 거절됐으면 다시 연결해야 한다. 연동을 내리고, 방의 차례는 건드리지 않는다. */
    @Test
    void marksTheConnectionForReconsentWhenTheTokenIsRejected() {
        reader.failWith(new IntegrationAccessTokenRejectedException("10401"));

        poll.pollDue();

        assertThat(connections.findById(connectionId).orElseThrow().status())
                .isEqualTo(IntegrationConnectionStatus.NEEDS_RECONSENT);
        assertThat(state().claimedUntil).isNull();
        assertThat(state().failures).isZero();
    }

    /** 다시 연결을 기다리는 연동의 방은 부르지 않는다 — 부르면 같은 거절만 돌아온다. */
    @Test
    void skipsRoomsOfConnectionsThatNeedReconsent() {
        connections.save(connections.findById(connectionId).orElseThrow().needingReconsent());

        assertThat(poll.pollDue()).isZero();
        assertThat(reader.calls).isEmpty();
    }

    /** 한 회차를 끝까지 적었으면, 곧바로 다시 돌아도(재시작) 제공자를 부르지 않는다. */
    @Test
    void doesNotCallTheProviderAgainAfterARecordedPoll() {
        reader.pages(page(post("p1", "a")));
        poll.pollDue();

        assertThat(poll.pollDue()).isZero();
        assertThat(reader.calls).hasSize(1);
    }

    /**
     * 방을 집은 서버가 읽기 전에 죽었다. 집어 둔 시간이 지나기 전에는 아무도 그 방을 부르지 않고, 지나면 한 번만
     * 부른다.
     */
    @Test
    void picksUpARoomLeftClaimedByADeadServerOnlyAfterTheClaimExpires() {
        reader.pages(page(post("p0", "old")));
        poll.pollDue();
        clock.advance(INTERVAL);
        rooms.claimDue(Set.of(BAND), clock.instant(), clock.instant().plus(Duration.ofMinutes(5)), 10);

        assertThat(poll.pollDue()).isZero();

        clock.advance(Duration.ofMinutes(6));
        reader.pages(page(post("p1", "새 글")));
        assertThat(poll.pollDue()).isEqualTo(1);
        assertThat(reader.calls).hasSize(2);
        assertThat(rooms.outbox).hasSize(1);
    }

    /**
     * 응답을 받았는데 적지 못했다. 아무것도 적히지 않았으므로 다음 차례에 그 방을 다시 부르고, 지문이 같아 결과도
     * 같다 — 같은 글이 상자에 두 번 들어가지 않는다.
     */
    @Test
    void rereadsARoomWhoseResultWasNotRecordedAndFetchesItOnce() {
        reader.pages(page(post("p0", "old")));
        poll.pollDue();
        clock.advance(INTERVAL);
        rooms.recordPollFailure = new IllegalStateException("connection lost before commit");
        reader.pages(page(post("p1", "새 글")));

        poll.pollDue();
        assertThat(rooms.outbox).isEmpty();
        assertThat(state().failures).isEqualTo(1);

        clock.advance(Duration.ofHours(4));
        reader.pages(page(post("p1", "새 글")));
        poll.pollDue();

        assertThat(rooms.outbox).hasSize(1);
    }

    private InMemoryPolledRooms.State state() {
        return rooms.states.get(new InMemoryPolledRooms.Key(connectionId, ROOM));
    }

    private static PolledPost post(String id, String text) {
        return new PolledPost(id, text, START.minus(Duration.ofDays(1)));
    }

    private static PolledPostPage page(PolledPost... posts) {
        return new PolledPostPage(List.of(posts), null);
    }

    private static PolledPostPage page(String next, PolledPost... posts) {
        return new PolledPostPage(List.of(posts), next);
    }

    /** 부를 때마다 준비해 둔 쪽을 하나씩 내준다. 부른 커서를 적어 둔다. */
    private static final class ScriptedReader implements RoomPostReader {

        final List<String> calls = new ArrayList<>();
        private final Deque<PolledPostPage> pages = new ArrayDeque<>();
        private RuntimeException failure;

        void pages(PolledPostPage... next) {
            pages.clear();
            pages.addAll(List.of(next));
        }

        void failWith(RuntimeException next) {
            failure = next;
        }

        @Override
        public String providerKey() {
            return BAND;
        }

        @Override
        public PolledPostPage read(IntegrationConnection connection, String externalRoomId, String cursor) {
            calls.add(cursor);
            if (failure != null) {
                RuntimeException thrown = failure;
                failure = null;
                throw thrown;
            }
            return pages.isEmpty() ? new PolledPostPage(List.of(), null) : pages.poll();
        }
    }

    private static final class TickingClock extends Clock {

        private Instant now;

        TickingClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
