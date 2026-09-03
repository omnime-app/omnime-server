package com.jaeychoi.omnime.infrastructure.observability;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class AlertThrottleTest {

    private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);
    private static final String WORKER_FAILURE = "InterpretationWorker|java.lang.IllegalStateException|loop failed";

    private final MovableClock clock = new MovableClock();

    @Test
    void letsTheFirstSightingOfAnErrorThrough() {
        AlertThrottle throttle = new AlertThrottle(FIVE_MINUTES, 12, clock);

        assertThat(throttle.admit(WORKER_FAILURE).allowed()).isTrue();
    }

    @Test
    void holdsTheSameErrorBackUntilTheCooldownIsOver() {
        AlertThrottle throttle = new AlertThrottle(FIVE_MINUTES, 12, clock);
        throttle.admit(WORKER_FAILURE);

        clock.advance(Duration.ofMinutes(4));
        assertThat(throttle.admit(WORKER_FAILURE).allowed()).isFalse();

        clock.advance(Duration.ofMinutes(2));
        assertThat(throttle.admit(WORKER_FAILURE).allowed()).isTrue();
    }

    /** 한 번 난 것과 이천 번 난 것은 다른 사건이다. 눌린 건수까지 지우면 그 둘이 같은 알림이 된다. */
    @Test
    void reportsHowManyItHeldBackWhenItFinallySpeaksAgain() {
        AlertThrottle throttle = new AlertThrottle(FIVE_MINUTES, 12, clock);
        throttle.admit(WORKER_FAILURE);
        for (int repeat = 0; repeat < 1_999; repeat++) {
            throttle.admit(WORKER_FAILURE);
        }

        clock.advance(Duration.ofMinutes(6));

        assertThat(throttle.admit(WORKER_FAILURE).suppressed()).isEqualTo(1_999);
    }

    /** 냉각은 지문마다 걸린다. 시끄러운 하나 때문에 처음 보는 에러가 함께 묻히면 안 된다. */
    @Test
    void keepsANoisyErrorFromCrowdingOutTheOneNobodyHasSeenBefore() {
        AlertThrottle throttle = new AlertThrottle(FIVE_MINUTES, 12, clock);
        for (int repeat = 0; repeat < 100; repeat++) {
            throttle.admit(WORKER_FAILURE);
        }

        assertThat(throttle.admit("HolidaySyncWorker|java.net.SocketTimeoutException|kasi timed out")
                        .allowed())
                .isTrue();
    }

    /** 서로 다른 에러가 한꺼번에 쏟아지면 지문이 전부 달라 냉각이 하나도 걸리지 않는다. 그때의 천장. */
    @Test
    void stopsAtTheMinuteCeilingWhenEveryErrorIsADifferentOne() {
        AlertThrottle throttle = new AlertThrottle(FIVE_MINUTES, 3, clock);

        long allowed = java.util.stream.IntStream.range(0, 50)
                .filter(index -> throttle.admit("connector-" + index).allowed())
                .count();

        assertThat(allowed).isEqualTo(3);
    }

    @Test
    void opensTheCeilingAgainOnceTheMinutePasses() {
        AlertThrottle throttle = new AlertThrottle(FIVE_MINUTES, 1, clock);
        throttle.admit("connector-a");
        assertThat(throttle.admit("connector-b").allowed()).isFalse();

        clock.advance(Duration.ofMinutes(2));

        assertThat(throttle.admit("connector-c").allowed()).isTrue();
    }

    private static final class MovableClock extends Clock {

        private Instant now = Instant.parse("2026-09-04T00:00:00Z");

        void advance(Duration amount) {
            now = now.plus(amount);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
