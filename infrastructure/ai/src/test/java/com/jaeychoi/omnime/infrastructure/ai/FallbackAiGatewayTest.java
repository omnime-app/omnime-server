package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;

class FallbackAiGatewayTest {

    @Test
    void fallsBackWhenPrimaryFailureIsRetryable() {
        AtomicInteger fallbackCalls = new AtomicInteger();
        AiGateway primary = request -> {
            throw new RetryableAiException("temporary", new RuntimeException());
        };
        AiGateway fallback = request -> {
            fallbackCalls.incrementAndGet();
            return new AiResponse("fallback", "fallback-model");
        };

        FallbackAiGateway gateway = new FallbackAiGateway(primary, fallback, true);

        AiResponse result = gateway.generate(new AiRequest("system", "hello", List.of()));

        assertThat(result.content()).isEqualTo("fallback");
        assertThat(result.model()).isEqualTo("fallback-model");
        assertThat(fallbackCalls).hasValue(1);
    }

    /**
     * 재시도할 만한 실패만 넘기면, 그 분류에 들지 않는 실패가 곧 해석 전체의 실패가 된다. 실제로
     * OpenRouter가 크레딧 부족으로 402를 돌려주자 보조 제공자를 놔둔 채 잡이 죽었다.
     */
    @Test
    void fallsBackOnAnyPrimaryFailure() {
        AtomicInteger fallbackCalls = new AtomicInteger();
        AiGateway primary = request -> {
            throw new IllegalStateException("402 Payment Required");
        };
        AiGateway fallback = request -> {
            fallbackCalls.incrementAndGet();
            return new AiResponse("fallback", "fallback-model");
        };

        FallbackAiGateway gateway = new FallbackAiGateway(primary, fallback, true);

        assertThat(gateway.generate(new AiRequest("system", "hello", List.of())).content())
                .isEqualTo("fallback");
        assertThat(fallbackCalls).hasValue(1);
    }

    /** 둘 다 실패하면 왜 폴백까지 갔는지도 함께 남아야 한다. 하나만 던지면 원인이 사라진다. */
    @Test
    void keepsPrimaryFailureWhenFallbackAlsoFails() {
        AiGateway primary = request -> {
            throw new IllegalStateException("primary down");
        };
        AiGateway fallback = request -> {
            throw new IllegalStateException("fallback down");
        };

        FallbackAiGateway gateway = new FallbackAiGateway(primary, fallback, true);

        assertThatThrownBy(() -> gateway.generate(new AiRequest("system", "hello", List.of())))
                .hasMessage("fallback down")
                .satisfies(thrown -> {
                    assertThat(thrown.getSuppressed()).hasSize(1);
                    assertThat(thrown.getSuppressed()[0]).hasMessage("primary down");
                });
    }

    @Test
    void rethrowsWhenFallbackIsDisabled() {
        AiGateway primary = request -> {
            throw new IllegalStateException("primary down");
        };
        AiGateway fallback = request -> new AiResponse("unused", "unused-model");

        FallbackAiGateway gateway = new FallbackAiGateway(primary, fallback, false);

        assertThatThrownBy(() -> gateway.generate(new AiRequest("system", "hello", List.of())))
                .hasMessage("primary down");
    }
}
