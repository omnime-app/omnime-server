package com.jaeychoi.omnime.domain.integration.message.membership;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;

/**
 * 받는 사람이 지금도 그 방에 있는지. 닫힌 쪽으로 실패하고(답하지 못하면 주지 않는다), 답은 10분 기억한다 —
 * "있다"도 "없다"도. 답하지 못한 것은 기억하지 않는다.
 */
class VerifyRoomMembershipTest {

    private static final Instant NOW = Instant.parse("2026-09-28T00:00:00Z");
    private static final Duration CACHE = Duration.ofMinutes(10);

    private final AtomicReference<Instant> memoryNow = new AtomicReference<>(NOW);
    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.InMemoryRoomMemberships memory =
            new IntegrationFixture.InMemoryRoomMemberships(memoryNow::get, CACHE);
    private final IntegrationFixture.StubRoomMembership webex = new IntegrationFixture.StubRoomMembership(WEBEX);

    private final VerifyRoomMembership verify = new VerifyRoomMembership(
            List.of(webex),
            memory,
            new RefreshIntegrationConnection(
                    connections,
                    new IntegrationFixture.StubOAuth(),
                    Duration.ofMinutes(5),
                    Clock.fixed(NOW, ZoneOffset.UTC)));

    @Test
    void asksTheProviderAndTrustsItsAnswer() {
        IntegrationConnection member = connect();
        IntegrationConnection left = connect();
        webex.members.add(member.id());

        assertThat(verify.isMember(member, "room-1")).isTrue();
        assertThat(verify.isMember(left, "room-1")).as("방을 나간 사람").isFalse();
    }

    /** 10분 안에는 같은 사람·같은 방을 다시 묻지 않는다. "없다"도 기억한다. 지나면 다시 묻는다. */
    @Test
    void remembersBothAnswersForTenMinutes() {
        IntegrationConnection member = connect();
        IntegrationConnection left = connect();
        webex.members.add(member.id());
        verify.isMember(member, "room-1");
        verify.isMember(left, "room-1");

        memoryNow.set(NOW.plus(CACHE).minusSeconds(1));
        boolean stillMember = verify.isMember(member, "room-1");
        boolean stillLeft = verify.isMember(left, "room-1");
        memoryNow.set(NOW.plus(CACHE));
        verify.isMember(member, "room-1");

        assertThat(stillMember).isTrue();
        assertThat(stillLeft).isFalse();
        assertThat(webex.asked).containsExactly(member.id(), left.id(), member.id());
    }

    /** 제공자가 답하지 못하면 이번에는 주지 않는다. 그 실패는 기억하지 않아, 다음 메시지에서 다시 묻는다. */
    @Test
    void leavesTheRecipientOutWhenTheProviderCannotAnswerAndDoesNotRememberThat() {
        IntegrationConnection member = connect();
        webex.members.add(member.id());
        webex.failing.add(member.id());

        boolean first = verify.isMember(member, "room-1");
        webex.failing.clear();
        boolean second = verify.isMember(member, "room-1");

        assertThat(first).isFalse();
        assertThat(second).isTrue();
        assertThat(webex.asked).hasSize(2);
    }

    /** 확인할 어댑터가 없는 제공자는 확인할 수 없다. 닫힌 쪽이다. */
    @Test
    void leavesTheRecipientOutWhenThereIsNoCheckForTheProvider() {
        IntegrationConnection slack = connections.save(IntegrationConnection.connect(
                UUID.randomUUID(),
                IntegrationFixture.TEAM_ID,
                "slack",
                identity(),
                tokens("xoxp-1", "refresh-1"),
                NOW));

        assertThat(verify.isMember(slack, "C1")).isFalse();
    }

    /** 다시 연결해야 하는 연동은 토큰으로 물을 수 없다. 주지 않는다. */
    @Test
    void leavesOutAConnectionThatNeedsToBeReconnected() {
        IntegrationConnection stale = connections.save(connect().needingReconsent());
        webex.members.add(stale.id());

        assertThat(verify.isMember(stale, "room-1")).isFalse();
        assertThat(webex.asked).isEmpty();
    }

    /** 본문을 읽어 온 연동은 읽기로 증명됐다. 기억해 두면 다음 메시지에서 제공자를 부르지 않는다. */
    @Test
    void remembersTheConnectionThatReadTheBodyAsVerified() {
        IntegrationConnection fetcher = connect();

        verify.rememberVerified(fetcher, "room-1");

        assertThat(verify.isMember(fetcher, "room-1")).isTrue();
        assertThat(webex.asked).isEmpty();
    }

    /** 기억이 흔들리면 기억 없이 제공자에게 묻는다. 기억이 없다고 사람을 빼지 않는다. */
    @Test
    void asksTheProviderWhenTheMemoryIsDown() {
        IntegrationConnection member = connect();
        webex.members.add(member.id());
        memory.failure = new IllegalStateException("redis is down");

        assertThat(verify.isMember(member, "room-1")).isTrue();
    }

    private IntegrationConnection connect() {
        return connections.save(IntegrationConnection.connect(
                UUID.randomUUID(),
                IntegrationFixture.TEAM_ID,
                WEBEX,
                identity(),
                tokens("access-1", "refresh-1"),
                NOW));
    }
}
