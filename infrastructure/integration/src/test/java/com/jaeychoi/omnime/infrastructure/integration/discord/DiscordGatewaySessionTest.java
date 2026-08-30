package com.jaeychoi.omnime.infrastructure.integration.discord;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * 연결을 굴리는 판단. 실제 접속 없이 확인할 수 있어야 하는 이유는 이 판단이 틀렸을 때 증상이 조용하기
 * 때문이다 — 좀비 판정을 놓치면 연결은 살아 있는데 메시지만 오지 않고, RESUME 조건을 잘못 보면 매번 새
 * 세션을 열어 끊긴 사이의 이벤트를 영영 받지 못한다.
 */
class DiscordGatewaySessionTest {

    private static final String SESSION_ID = "8bfe1e5e0b8a4b1c9f6a2d3e4f5a6b7c";
    private static final String RESUME_URL = "wss://gateway-us-east1-b.discord.gg";

    private final DiscordGatewaySession session = new DiscordGatewaySession();

    /** 갓 만든 세션에는 이어 붙일 것이 없다. 여기서 RESUME을 보내면 Discord가 거절한다. */
    @Test
    void cannotResumeBeforeItHasEverBeenReady() {
        assertThat(session.canResume()).isFalse();
    }

    /**
     * READY만으로는 부족하다. 어디까지 받았는지를 말할 순번이 없으면 이어 붙일 지점을 정할 수 없다.
     */
    @Test
    void cannotResumeUntilItHasBothTheSessionAndASequence() {
        session.ready(SESSION_ID, RESUME_URL);

        assertThat(session.canResume()).isFalse();

        session.recordSequence(3);

        assertThat(session.canResume()).isTrue();
    }

    /** 마지막으로 받은 순번을 들고 있는다. RESUME과 하트비트가 이 값으로 "여기까지 받았다"고 말한다. */
    @Test
    void keepsTheSequenceOfTheLastEventItSaw() {
        session.recordSequence(3);
        session.recordSequence(11);

        assertThat(session.sequence()).contains(11L);
    }

    /**
     * 이어 붙일 때는 처음 붙은 곳이 아니라 그 세션을 들고 있는 서버로 가야 한다. READY가 그 주소를 함께
     * 준다.
     */
    @Test
    void remembersWhereTheSessionLivesSoAResumeGoesBackToTheSameServer() {
        session.ready(SESSION_ID, RESUME_URL);

        assertThat(session.resumeGatewayUrl()).contains(RESUME_URL);
        assertThat(session.sessionId()).contains(SESSION_ID);
    }

    /** 보낸 하트비트에 응답이 오기 전까지 이 연결은 확인되지 않은 상태다. */
    @Test
    void treatsAnUnacknowledgedHeartbeatAsAZombieConnection() {
        session.heartbeatSent();

        assertThat(session.isZombie()).isTrue();

        session.heartbeatAcknowledged();

        assertThat(session.isZombie()).isFalse();
    }

    /** 아무것도 보내지 않았으면 좀비가 아니다. 그렇지 않으면 붙자마자 스스로 끊는다. */
    @Test
    void isNotAZombieBeforeItHasSentAnything() {
        assertThat(session.isZombie()).isFalse();
    }

    /**
     * 새 소켓의 첫 하트비트가 이전 연결의 미응답을 물려받으면 안 된다. 그러면 붙을 때마다 첫 하트비트에서
     * 좀비로 판정돼 영원히 재접속만 반복한다.
     */
    @Test
    void doesNotCarryTheOldConnectionsMissingAcknowledgementIntoTheNextOne() {
        session.ready(SESSION_ID, RESUME_URL);
        session.recordSequence(3);
        session.heartbeatSent();

        session.disconnected();

        assertThat(session.isZombie()).isFalse();
        assertThat(session.canResume()).as("연결만 끊고 세션은 남긴다").isTrue();
    }

    /**
     * 이어 붙일 수 없다는 통보를 받으면 세션을 버린다. 남겨 두면 다음 접속이 죽은 세션으로 RESUME을
     * 시도하고 다시 거절당하는 것을 반복한다.
     */
    @Test
    void forgetsTheSessionOnceDiscordSaysItCannotBeResumed() {
        session.ready(SESSION_ID, RESUME_URL);
        session.recordSequence(3);
        session.heartbeatSent();

        session.invalidate();

        assertThat(session.canResume()).isFalse();
        assertThat(session.sessionId()).isEmpty();
        assertThat(session.sequence()).isEmpty();
        assertThat(session.isZombie()).isFalse();
    }
}
