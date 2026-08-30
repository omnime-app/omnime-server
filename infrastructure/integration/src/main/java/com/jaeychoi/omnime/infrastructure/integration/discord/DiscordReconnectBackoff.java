package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.time.Duration;
import java.util.function.DoubleSupplier;

/**
 * 끊긴 뒤 다시 붙기까지 기다릴 시간.
 *
 * <p>끊길 때마다 곧바로 다시 붙으면 안 된다. Discord는 짧은 시간에 반복되는 IDENTIFY를 세션 시작
 * 한도로 세고, 그 한도를 넘기면 하루 단위로 열리는 창이 닫힐 때까지 봇이 아예 붙지 못한다. 제공자가
 * 흔들리는 동안 우리가 재시도로 그것을 밀어붙이면, 제공자가 돌아온 뒤에도 우리만 못 붙는다.
 *
 * <p>지터를 섞는 이유는 인스턴스가 여럿일 때 같은 순간에 함께 끊기고 함께 다시 붙는 것을 막기 위해서다.
 * 정확히 같은 시각에 몰리면 우리가 스스로 만든 부하가 다음 실패의 원인이 된다.
 *
 * <p>지터의 출처를 인자로 받는다. 그래야 이 계산이 실제 접속 없이 확인된다.
 */
final class DiscordReconnectBackoff {

    static final Duration INITIAL_DELAY = Duration.ofSeconds(1);
    static final Duration MAX_DELAY = Duration.ofMinutes(2);

    /** 대기 시간의 이만큼이 지터로 흔들린다. 나머지는 고정이라 최소 간격이 보장된다. */
    private static final double JITTER_SHARE = 0.5;

    private static final int MAX_DOUBLINGS = 20;

    private final DoubleSupplier jitter;

    private int attempts;

    DiscordReconnectBackoff(DoubleSupplier jitter) {
        this.jitter = jitter;
    }

    /** 다음 재시도까지 기다릴 시간. 부를 때마다 두 배로 늘고 상한에서 멈춘다. */
    Duration next() {
        long base = Math.min(MAX_DELAY.toMillis(), INITIAL_DELAY.toMillis() << Math.min(attempts, MAX_DOUBLINGS));
        attempts++;
        long fixed = (long) (base * (1 - JITTER_SHARE));
        long spread = (long) (base * JITTER_SHARE * clamped(jitter.getAsDouble()));
        return Duration.ofMillis(fixed + spread);
    }

    /** 붙는 데 성공했다. 다음에 끊기면 다시 처음부터 기다린다. */
    void reset() {
        attempts = 0;
    }

    private static double clamped(double value) {
        if (value < 0) {
            return 0;
        }
        return Math.min(value, 1);
    }
}
