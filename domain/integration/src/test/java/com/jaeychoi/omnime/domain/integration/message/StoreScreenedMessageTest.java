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
import com.jaeychoi.omnime.domain.integration.message.membership.VerifyRoomMembership;

/**
 * 관문을 통과한 방 메시지를 받는 사람마다 저장한다. 본문과 판정은 한 번이고 여기서부터 사람마다다. 그
 * 저장이 재전송을 막는 마지막 지점이기도 하다.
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

    @Test
    void storesTheMessageWithItsScoreAndHandsBackWhatInterpretationNeeds() {
        UUID connectionId = connect(USER_ID);

        List<AcceptedMessage> accepted = store.store(candidate("message-1", connectionId), 0.42f);

        assertThat(accepted)
                .extracting(AcceptedMessage::userId, AcceptedMessage::providerKey, AcceptedMessage::text)
                .containsExactly(tuple(USER_ID, WEBEX, "내일 3시에 회의"));
        assertThat(messages.saved)
                .extracting(ReceivedMessage::externalMessageId, ReceivedMessage::relevanceScore)
                .containsExactly(tuple("message-1", 0.42f));
    }

    /**
     * 같은 방을 셋이 골랐으면 한 번 판정한 메시지가 세 사람 몫으로 저장되고 해석도 셋으로 넘어간다 —
     * 지금까지와 같은 모양이다. 달라진 것은 그 앞(본문 조회와 관문)이 한 번이라는 것뿐이다.
     */
    @Test
    void storesOneRowAndHandsOnePieceToInterpretationForEveryRecipient() {
        UUID first = connect(USER_ID);
        UUID otherUser = UUID.randomUUID();
        UUID second = connect(otherUser);
        UUID thirdUser = UUID.randomUUID();
        UUID third = connect(thirdUser);
        membership.members.addAll(List.of(second, third));

        List<AcceptedMessage> accepted = store.store(candidate("message-1", first, second, third), 0.42f);

        assertThat(accepted).extracting(AcceptedMessage::userId).containsExactly(USER_ID, otherUser, thirdUser);
        assertThat(messages.saved)
                .extracting(ReceivedMessage::connectionId, ReceivedMessage::externalMessageId)
                .containsExactly(tuple(first, "message-1"), tuple(second, "message-1"), tuple(third, "message-1"));
    }

    /** 판정하지 못한 것은 점수가 없다. NaN을 넣으면 나중에 분포를 볼 때 실제 점수와 섞인다. */
    @Test
    void storesAMessageThatCouldNotBeScored() {
        UUID connectionId = connect(USER_ID);

        store.store(candidate("message-1", connectionId), null);

        assertThat(messages.saved.getFirst().relevanceScore()).isNull();
    }

    /** 제공자가 같은 메시지를 두 번 보내도 저장은 한 번이다. 두 번째는 해석으로도 넘어가지 않는다. */
    @Test
    void storesTheSameProviderMessageOnlyOnce() {
        UUID connectionId = connect(USER_ID);
        store.store(candidate("message-1", connectionId), 0.42f);

        List<AcceptedMessage> retry = store.store(candidate("message-1", connectionId), 0.42f);

        assertThat(retry).isEmpty();
        assertThat(messages.saved).hasSize(1);
    }

    /**
     * 웹훅과 판정 사이에 연동이 지워질 수 있다. 없는 연동으로 넣으면 외래 키 위반이 나고, 저장소는
     * 제약 위반을 "이미 있다"로 읽으므로 사라진 연동이 중복으로 둔갑한다. 다른 사람 몫은 그대로 저장된다.
     */
    @Test
    void skipsOnlyTheRecipientWhoseConnectionIsGone() {
        UUID kept = connect(USER_ID);
        membership.members.add(kept);

        List<AcceptedMessage> accepted = store.store(candidate("message-1", UUID.randomUUID(), kept), 0.42f);

        assertThat(accepted).extracting(AcceptedMessage::userId).containsExactly(USER_ID);
        assertThat(messages.saved).extracting(ReceivedMessage::connectionId).containsExactly(kept);
    }

    /**
     * 방을 고른 기록은 방을 나간 뒤에도 남는다. 나눠 주기 직전에 제공자에게 지금도 있는지 묻고, 없다고 하면 그
     * 사람 몫은 한 줄도 쓰지 않는다.
     */
    @Test
    void storesNothingForARecipientWhoLeftTheRoom() {
        UUID fetcher = connect(USER_ID);
        UUID stayed = connect(UUID.randomUUID());
        UUID left = connect(UUID.randomUUID());
        membership.members.add(stayed);

        store.store(candidate("message-1", fetcher, stayed, left), 0.42f);

        assertThat(messages.saved).extracting(ReceivedMessage::connectionId).containsExactly(fetcher, stayed);
    }

    /** 제공자가 답하지 못하면 이번 메시지는 그 사람에게 주지 않는다(닫힌 쪽으로 실패). */
    @Test
    void storesNothingForARecipientWhoseMembershipCouldNotBeChecked() {
        UUID fetcher = connect(USER_ID);
        UUID unknown = connect(UUID.randomUUID());
        membership.members.add(unknown);
        membership.failing.add(unknown);

        store.store(candidate("message-1", fetcher, unknown), 0.42f);

        assertThat(messages.saved).extracting(ReceivedMessage::connectionId).containsExactly(fetcher);
    }

    /** 본문을 읽어 온 연동은 읽기로 증명됐다. 제공자에게 따로 묻지 않는다. */
    @Test
    void countsTheConnectionThatReadTheBodyAsVerified() {
        UUID fetcher = connect(USER_ID);

        store.store(candidate("message-1", fetcher), 0.42f);

        assertThat(membership.asked).isEmpty();
        assertThat(messages.saved).extracting(ReceivedMessage::connectionId).containsExactly(fetcher);
    }

    /** 받을 사람이 없는 메시지는 실릴 수 없다. 대기열에서 그런 값을 읽으면 읽을 수 없는 값으로 버린다. */
    @Test
    void refusesACandidateWithNoRecipients() {
        assertThatThrownBy(() -> new ScreeningCandidate(
                        UUID.randomUUID(), List.of(), "room-1", "message-1", "내일 3시에 회의", SENT_AT, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private UUID connect(UUID userId) {
        return connections
                .save(IntegrationConnection.connect(userId, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW))
                .id();
    }

    private static ScreeningCandidate candidate(String externalMessageId, UUID... recipients) {
        return new ScreeningCandidate(
                recipients[0], List.of(recipients), "room-1", externalMessageId, "내일 3시에 회의", SENT_AT, NOW);
    }
}
