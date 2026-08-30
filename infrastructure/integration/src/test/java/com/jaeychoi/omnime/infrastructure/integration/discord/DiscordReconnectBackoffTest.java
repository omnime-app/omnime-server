package com.jaeychoi.omnime.infrastructure.integration.discord;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/**
 * 재접속 간격. 끊길 때마다 곧바로 다시 붙으면 Discord가 세션 시작 한도로 세고, 그 한도를 넘기면 창이
 * 다시 열릴 때까지 봇이 아예 붙지 못한다 — 제공자가 흔들리는 동안 우리 재시도가 그것을 밀어붙이면
 * 제공자가 돌아온 뒤에도 우리만 못 붙는다.
 */
class DiscordReconnectBackoffTest {

    /** 지터를 고정해 간격 자체를 본다. */
    private final DiscordReconnectBackoff backoff = new DiscordReconnectBackoff(() -> 0.0);

    @Test
    void doublesTheDelayEveryTimeTheConnectionFailsAgain() {
        assertThat(backoff.next()).isEqualTo(Duration.ofMillis(500));
        assertThat(backoff.next()).isEqualTo(Duration.ofMillis(1_000));
        assertThat(backoff.next()).isEqualTo(Duration.ofMillis(2_000));
        assertThat(backoff.next()).isEqualTo(Duration.ofMillis(4_000));
    }

    /** 상한이 없으면 며칠 뒤 재시도하는 값이 나온다. 제공자가 돌아와도 우리가 붙지 않는다. */
    @Test
    void stopsGrowingAtTheCeilingSoItAlwaysComesBackEventually() {
        for (int attempt = 0; attempt < 50; attempt++) {
            backoff.next();
        }

        assertThat(backoff.next()).isLessThanOrEqualTo(DiscordReconnectBackoff.MAX_DELAY);
        assertThat(backoff.next()).isGreaterThanOrEqualTo(DiscordReconnectBackoff.MAX_DELAY.dividedBy(2));
    }

    /** 붙는 데 성공했으면 다음 실패는 처음부터다. 초기화하지 않으면 한 번 흔들린 서버가 영원히 느리다. */
    @Test
    void startsOverOnceItManagedToConnect() {
        backoff.next();
        backoff.next();
        backoff.next();

        backoff.reset();

        assertThat(backoff.next()).isEqualTo(Duration.ofMillis(500));
    }

    /**
     * 지터는 간격을 흔들되 0으로 만들지 않는다. 인스턴스가 여럿일 때 같은 순간에 함께 다시 붙는 것을
     * 막는 것이 목적이지, 즉시 재시도를 허용하는 것이 아니다.
     */
    @Test
    void spreadsTheDelayWithoutEverCollapsingItToZero() {
        DiscordReconnectBackoff jittered = new DiscordReconnectBackoff(() -> 1.0);

        assertThat(jittered.next()).isEqualTo(DiscordReconnectBackoff.INITIAL_DELAY);
        assertThat(new DiscordReconnectBackoff(() -> 0.0).next())
                .isEqualTo(DiscordReconnectBackoff.INITIAL_DELAY.dividedBy(2));
    }

    /** 지터 출처가 범위를 벗어난 값을 줘도 간격은 그 자리를 지킨다. */
    @Test
    void clampsAJitterSourceThatAnswersOutsideZeroToOne() {
        assertThat(new DiscordReconnectBackoff(() -> -5.0).next())
                .isEqualTo(DiscordReconnectBackoff.INITIAL_DELAY.dividedBy(2));
        assertThat(new DiscordReconnectBackoff(() -> 5.0).next()).isEqualTo(DiscordReconnectBackoff.INITIAL_DELAY);
    }
}
