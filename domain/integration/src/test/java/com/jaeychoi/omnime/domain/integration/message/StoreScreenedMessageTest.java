package com.jaeychoi.omnime.domain.integration.message;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;

/** 관문을 통과한 것만 저장된다. 그 저장이 재전송을 막는 유일한 지점이 됐다. */
class StoreScreenedMessageTest {

    private static final Instant SENT_AT = Instant.parse("2026-08-28T23:59:00Z");
    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.InMemoryReceivedMessages messages =
            new IntegrationFixture.InMemoryReceivedMessages();

    private final StoreScreenedMessage store = new StoreScreenedMessage(messages, connections);

    @Test
    void storesTheMessageWithItsScoreAndHandsBackWhatInterpretationNeeds() {
        UUID connectionId = connect();

        Optional<AcceptedMessage> accepted = store.store(candidate(connectionId, "message-1"), 0.42f);

        assertThat(accepted)
                .get()
                .extracting(AcceptedMessage::userId, AcceptedMessage::providerKey, AcceptedMessage::text)
                .containsExactly(USER_ID, WEBEX, "내일 3시에 회의");
        assertThat(messages.saved)
                .extracting(ReceivedMessage::externalMessageId, ReceivedMessage::relevanceScore)
                .containsExactly(tuple("message-1", 0.42f));
    }

    /** 판정하지 못한 것은 점수가 없다. NaN을 넣으면 나중에 분포를 볼 때 실제 점수와 섞인다. */
    @Test
    void storesAMessageThatCouldNotBeScored() {
        UUID connectionId = connect();

        store.store(candidate(connectionId, "message-1"), null);

        assertThat(messages.saved.getFirst().relevanceScore()).isNull();
    }

    /** 제공자가 같은 메시지를 두 번 보내도 저장은 한 번이다. 두 번째는 해석으로도 넘어가지 않는다. */
    @Test
    void storesTheSameProviderMessageOnlyOnce() {
        UUID connectionId = connect();
        store.store(candidate(connectionId, "message-1"), 0.42f);

        Optional<AcceptedMessage> retry = store.store(candidate(connectionId, "message-1"), 0.42f);

        assertThat(retry).isEmpty();
        assertThat(messages.saved).hasSize(1);
    }

    /**
     * 웹훅과 판정 사이에 연동이 지워질 수 있다. 없는 연동으로 넣으면 외래 키 위반이 나고, 저장소는
     * 제약 위반을 "이미 있다"로 읽으므로 사라진 연동이 중복으로 둔갑한다.
     */
    @Test
    void storesNothingWhenTheConnectionIsGone() {
        Optional<AcceptedMessage> accepted = store.store(candidate(UUID.randomUUID(), "message-1"), 0.42f);

        assertThat(accepted).isEmpty();
        assertThat(messages.saved).isEmpty();
    }

    private UUID connect() {
        return connections
                .save(IntegrationConnection.connect(USER_ID, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW))
                .id();
    }

    private static ScreeningCandidate candidate(UUID connectionId, String externalMessageId) {
        return new ScreeningCandidate(connectionId, "room-1", externalMessageId, "내일 3시에 회의", SENT_AT, NOW);
    }
}
