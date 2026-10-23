package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Status;

import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;

/**
 * readiness는 모델 준비가 끝나야 UP이다. 실패하거나 너무 오래 걸려도 UP이다 — 모델 때문에 배포를 세우지 않는다.
 */
class EmbeddingWarmUpTest {

    private final MovingClock clock = new MovingClock();
    private final List<String> calls = new ArrayList<>();

    @Test
    void holdsReadinessUntilTheModelIsWarmedAndSettled() {
        EmbeddingWarmUp warmUp = new EmbeddingWarmUp(gateway(false), true, clock);
        warmUp.started();

        assertThat(warmUp.health().getStatus()).isEqualTo(Status.OUT_OF_SERVICE);

        warmUp.warmUp();

        assertThat(warmUp.health().getStatus()).isEqualTo(Status.UP);
        assertThat(calls).as("올린 뒤 GC를 치르고 한 번 더 계산한다").hasSize(2);
    }

    /** 모델 없이도 서버는 떠야 한다. 판정은 통과시키고 빈 꼬리표는 나중에 채운다. */
    @Test
    void releasesReadinessWhenTheWarmUpFails() {
        EmbeddingWarmUp warmUp = new EmbeddingWarmUp(gateway(true), true, clock);
        warmUp.started();

        warmUp.warmUp();

        assertThat(warmUp.health().getStatus()).isEqualTo(Status.UP);
    }

    /** 배포는 readiness를 5분 기다린다. 그 안에서 놓아준다. */
    @Test
    void releasesReadinessAfterTheTimeoutEvenIfStillWarming() {
        EmbeddingWarmUp warmUp = new EmbeddingWarmUp(gateway(false), true, clock);
        warmUp.started();

        clock.advance(EmbeddingWarmUp.READINESS_TIMEOUT);
        assertThat(warmUp.health().getStatus()).isEqualTo(Status.OUT_OF_SERVICE);

        clock.advance(Duration.ofSeconds(1));
        assertThat(warmUp.health().getStatus()).isEqualTo(Status.UP);
    }

    @Test
    void isReadyFromTheStartWhenTheWarmUpIsTurnedOff() {
        EmbeddingWarmUp warmUp = new EmbeddingWarmUp(gateway(false), false, clock);

        assertThat(warmUp.health().getStatus()).isEqualTo(Status.UP);
    }

    private EmbeddingGateway gateway(boolean failing) {
        return new EmbeddingGateway() {
            @Override
            public String model() {
                return "fake";
            }

            @Override
            public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
                if (failing) {
                    throw new IllegalStateException("model unavailable");
                }
                calls.addAll(texts);
                return texts.stream().map(text -> List.of(1f)).toList();
            }
        };
    }

    private static final class MovingClock extends Clock {

        private Instant now = Instant.parse("2026-10-23T00:00:00Z");

        void advance(Duration by) {
            now = now.plus(by);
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
