package com.jaeychoi.omnime.domain.integration.message;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.bundle.BundledMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundle;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleKey;
import com.jaeychoi.omnime.domain.integration.message.membership.VerifyRoomMembership;

/**
 * 관문을 통과한 방 메시지를 받는 사람마다 저장한다. 본문과 판정은 한 번이고 여기서부터 사람마다다. 그
 * 저장이 재전송을 막는 마지막 지점이기도 하다. 들어오는 모양은 둘 — 방 묶음(웹훅 제공자)과 글 하나(네이버 밴드)다.
 */
class StoreScreenedMessageTest {

    private static final Instant SENT_AT = Instant.parse("2026-08-28T23:59:00Z");
    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.InMemoryReceivedMessages messages =
            new IntegrationFixture.InMemoryReceivedMessages();

    private final IntegrationFixture.StubRoomMembership membership = new IntegrationFixture.StubRoomMembership(WEBEX);

    private final StoreScreenedMessage store = new StoreScreenedMessage(
            messages,
            connections,
            new VerifyRoomMembership(
                    List.of(membership),
                    new IntegrationFixture.InMemoryRoomMemberships(() -> NOW, Duration.ofMinutes(10)),
                    new RefreshIntegrationConnection(
                            connections,
                            new IntegrationFixture.StubOAuth(),
                            Duration.ofMinutes(5),
                            Clock.fixed(NOW, ZoneOffset.UTC))));

    /** 밴드 글 하나 — 읽어 온 연동 한 사람 몫으로 저장되고 요청 하나로 넘어간다. 묶음도 가명도 없다. */
    @Test
    void storesAPolledPostForTheConnectionThatReadIt() {
        UUID connectionId = connect(USER_ID);

        List<AcceptedDelivery> accepted = store.store(polled("post-1", connectionId), 0.42f);

        assertThat(accepted).singleElement().satisfies(delivery -> {
            assertThat(delivery.connectionId()).isEqualTo(connectionId);
            assertThat(delivery.userId()).isEqualTo(USER_ID);
            assertThat(delivery.providerKey()).isEqualTo(WEBEX);
            assertThat(delivery.externalRoomId()).isEqualTo("room-1");
            assertThat(delivery.bundleId()).isNull();
            assertThat(delivery.messages())
                    .extracting(AcceptedMessage::text, AcceptedMessage::occurredAt, AcceptedMessage::speaker)
                    .containsExactly(tuple("내일 3시에 회의", SENT_AT, null));
        });
        assertThat(messages.saved)
                .extracting(ReceivedMessage::externalMessageId, ReceivedMessage::relevanceScore)
                .containsExactly(tuple("post-1", 0.42f));
    }

    /** 판정하지 못한 것은 점수가 없다. NaN을 넣으면 나중에 분포를 볼 때 실제 점수와 섞인다. */
    @Test
    void storesAMessageThatCouldNotBeScored() {
        UUID connectionId = connect(USER_ID);

        store.store(polled("post-1", connectionId), null);

        assertThat(messages.saved.getFirst().relevanceScore()).isNull();
    }

    /** 같은 글이 두 번 실려도 저장은 한 번이다. 두 번째는 해석으로도 넘어가지 않는다. */
    @Test
    void storesTheSameProviderMessageOnlyOnce() {
        UUID connectionId = connect(USER_ID);
        store.store(polled("post-1", connectionId), 0.42f);

        List<AcceptedDelivery> retry = store.store(polled("post-1", connectionId), 0.42f);

        assertThat(retry).isEmpty();
        assertThat(messages.saved).hasSize(1);
    }

    /**
     * 묶음을 받을 사람은 묶음의 말을 하나라도 받을 연동 가운데 지금도 그 방에 있는 사람이다. 본문을 읽어 온 연동은 읽기로 증명돼
     * 묻지 않고, 나간 사람·확인하지 못한 사람·그사이 지워진 연동은 빠진다.
     */
    @Test
    void bundleRecipientsAreThoseStillInTheRoom() {
        UUID fetcher = connect(USER_ID);
        UUID stayed = connect(UUID.randomUUID());
        UUID left = connect(UUID.randomUUID());
        UUID unknown = connect(UUID.randomUUID());
        UUID gone = UUID.randomUUID();
        membership.members.addAll(List.of(stayed, unknown));
        membership.failing.add(unknown);
        RoomBundle bundle = bundle(message("m1", "u1", SENT_AT, fetcher, fetcher, stayed, left, unknown, gone));

        List<IntegrationConnection> recipients = store.bundleRecipients(bundle);

        assertThat(recipients).extracting(IntegrationConnection::id).containsExactly(fetcher, stayed);
        assertThat(membership.asked).doesNotContain(fetcher);
    }

    /**
     * 받는 사람 몫으로 묶음의 말을 전부 저장하고 <b>요청 하나</b>로 넘긴다 — 방에 올라온 차례로, 말마다 제 올라온 시각과 가명을
     * 달고. 가명은 처음 말한 차례대로이고 같은 사람은 같은 글자다. 제공자의 사용자 id는 어디에도 남지 않는다.
     */
    @Test
    void storesTheWholeBundleForARecipientAsOneDeliveryInPostedOrderWithPseudonyms() {
        UUID fetcher = connect(USER_ID);
        Instant first = SENT_AT;
        RoomBundle bundle = bundle(
                message("m3", "U-kim", first.plusSeconds(120), fetcher, fetcher),
                message("m1", "U-kim", first, fetcher, fetcher),
                message("m2", "U-lee", first.plusSeconds(60), fetcher, fetcher));
        IntegrationConnection recipient = connections.findById(fetcher).orElseThrow();

        AcceptedDelivery delivery = store.storeBundleFor(bundle, recipient).orElseThrow();

        assertThat(delivery.bundleId()).isEqualTo(bundle.id());
        assertThat(delivery.externalRoomId()).isEqualTo("room-1");
        assertThat(delivery.messages())
                .extracting(AcceptedMessage::text, AcceptedMessage::occurredAt, AcceptedMessage::speaker)
                .containsExactly(
                        tuple("말 m1", first, "A"),
                        tuple("말 m2", first.plusSeconds(60), "B"),
                        tuple("말 m3", first.plusSeconds(120), "A"));
        assertThat(messages.saved)
                .extracting(ReceivedMessage::externalMessageId)
                .containsExactly("m1", "m2", "m3");
        assertThat(messages.saved.toString()).doesNotContain("U-kim").doesNotContain("U-lee");
    }

    /** 말마다 받을 사람이 다를 수 있다(그사이 방을 고른 사람). 받는 사람은 제 몫의 말만 받는다. */
    @Test
    void storesOnlyTheMessagesTheRecipientWasToReceive() {
        UUID fetcher = connect(USER_ID);
        UUID joined = connect(UUID.randomUUID());
        membership.members.add(joined);
        RoomBundle bundle = bundle(
                message("m1", "u1", SENT_AT, fetcher, fetcher),
                message("m2", "u2", SENT_AT.plusSeconds(30), fetcher, fetcher, joined));

        AcceptedDelivery delivery = store.storeBundleFor(
                        bundle, connections.findById(joined).orElseThrow())
                .orElseThrow();

        assertThat(delivery.messages())
                .extracting(AcceptedMessage::text, AcceptedMessage::speaker)
                .as("가명은 묶음 전체에서 붙인다 — 이 사람이 받지 않은 말의 사람도 제 글자를 지킨다")
                .containsExactly(tuple("말 m2", "B"));
    }

    /**
     * 나눠 주다 죽은 묶음을 이어받아 다시 저장해도 두 번 넘기지 않는다 — 이미 저장된 말은 빠지고, 남은 것이 없으면 빈 값이다. 저장과
     * 해석 잡은 한 트랜잭션이라 저장만 남아 있는 일이 없다.
     */
    @Test
    void storingTheSameBundleAgainHandsNothingOn() {
        UUID fetcher = connect(USER_ID);
        RoomBundle bundle = bundle(message("m1", "u1", SENT_AT, fetcher, fetcher));
        IntegrationConnection recipient = connections.findById(fetcher).orElseThrow();
        store.storeBundleFor(bundle, recipient);

        assertThat(store.storeBundleFor(bundle, recipient)).isEmpty();
        assertThat(messages.saved).hasSize(1);
    }

    /** 받을 사람이 없는 메시지는 실릴 수 없다. 대기열에서 그런 값을 읽으면 읽을 수 없는 값으로 버린다. */
    @Test
    void refusesACandidateWithNoRecipients() {
        assertThatThrownBy(() -> new ScreeningCandidate(
                        UUID.randomUUID(), List.of(), "room-1", "message-1", "내일 3시에 회의", SENT_AT, NOW, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private UUID connect(UUID userId) {
        return connections
                .save(IntegrationConnection.connect(
                        userId, IntegrationFixture.TEAM_ID, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW))
                .id();
    }

    private static ScreeningCandidate polled(String externalMessageId, UUID connectionId) {
        return new ScreeningCandidate(
                connectionId, List.of(connectionId), "room-1", externalMessageId, "내일 3시에 회의", SENT_AT, NOW, null);
    }

    private static RoomBundle bundle(BundledMessage... messages) {
        return new RoomBundle(UUID.randomUUID(), new RoomBundleKey(WEBEX, "room-1"), NOW, List.of(messages), List.of());
    }

    private static BundledMessage message(
            String externalMessageId, String author, Instant postedAt, UUID fetchedBy, UUID... recipients) {
        return new BundledMessage(
                externalMessageId,
                author,
                "말 " + externalMessageId,
                postedAt,
                NOW,
                0.42f,
                fetchedBy,
                List.of(recipients));
    }
}
