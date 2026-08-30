package com.jaeychoi.omnime.infrastructure.integration.discord;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * 끊긴 이유를 읽는 판단. 전부 재접속으로 취급하면 설정이 틀린 채로 영원히 재시도하며 세션 시작 한도를
 * 태우고, 전부 포기로 취급하면 제공자가 잠깐 흔들린 날 수신이 멈춘 채로 남는다.
 */
class DiscordCloseCodeTest {

    /**
     * 봇 토큰이 틀렸거나 콘솔에서 {@code MESSAGE_CONTENT}가 꺼져 있으면 몇 번을 붙어도 같은 답이다.
     * 사람이 고쳐야 한다.
     */
    @Test
    void stopsRetryingWhenOnlyAPersonCanFixIt() {
        assertThat(DiscordCloseCode.reconnectsAfter(4004))
                .as("AUTHENTICATION_FAILED")
                .isFalse();
        assertThat(DiscordCloseCode.reconnectsAfter(4014))
                .as("DISALLOWED_INTENTS")
                .isFalse();
        assertThat(DiscordCloseCode.reconnectsAfter(4013)).as("INVALID_INTENTS").isFalse();
        assertThat(DiscordCloseCode.reconnectsAfter(4012))
                .as("INVALID_API_VERSION")
                .isFalse();
    }

    /** 나머지는 다시 붙는다. 회복 가능한 상황에서 멈추면 사람이 서버를 다시 띄우기 전까지 수신이 없다. */
    @Test
    void keepsRetryingEverythingThatCanFixItself() {
        assertThat(DiscordCloseCode.reconnectsAfter(4000)).as("UNKNOWN_ERROR").isTrue();
        assertThat(DiscordCloseCode.reconnectsAfter(4008)).as("RATE_LIMITED").isTrue();
        assertThat(DiscordCloseCode.reconnectsAfter(4009))
                .as("SESSION_TIMED_OUT")
                .isTrue();
    }

    /**
     * 세션이 남아 있지 않은 이유로 끊긴 것에 RESUME을 보내면 다시 거절당한다. 그때는 새 세션을 여는 것이
     * 맞다.
     */
    @Test
    void opensAFreshSessionWhenThereIsNothingLeftToResume() {
        assertThat(DiscordCloseCode.resumesAfter(4009)).as("SESSION_TIMED_OUT").isFalse();
        assertThat(DiscordCloseCode.resumesAfter(4007)).as("INVALID_SEQUENCE").isFalse();
        assertThat(DiscordCloseCode.resumesAfter(4003)).as("NOT_AUTHENTICATED").isFalse();
    }

    /** 이어 붙일 수 있는 것은 이어 붙인다. 새 세션을 열면 끊긴 사이의 이벤트를 받지 못한다. */
    @Test
    void resumesWhateverStillHasASessionBehindIt() {
        assertThat(DiscordCloseCode.resumesAfter(4000)).as("UNKNOWN_ERROR").isTrue();
        assertThat(DiscordCloseCode.resumesAfter(4008)).as("RATE_LIMITED").isTrue();
    }

    /**
     * 표에 없는 코드는 다시 붙고 이어 붙인다. 우리가 모르는 이유를 영구 실패로 읽으면, 실제로는 회복
     * 가능한 상황에서 수신이 멈춘 채로 남는다.
     */
    @Test
    void treatsAnUndocumentedCodeAsSomethingWorthRetrying() {
        assertThat(DiscordCloseCode.of(4999)).isEmpty();
        assertThat(DiscordCloseCode.reconnectsAfter(4999)).isTrue();
        assertThat(DiscordCloseCode.resumesAfter(4999)).isTrue();
        assertThat(DiscordCloseCode.reconnectsAfter(1006)).as("네트워크가 그냥 끊긴 경우").isTrue();
    }
}
