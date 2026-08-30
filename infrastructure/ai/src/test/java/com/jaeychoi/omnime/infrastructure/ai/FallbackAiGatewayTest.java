package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;

class FallbackAiGatewayTest {

    @Test
    void fallsBackOnlyWhenPrimaryFailureIsRetryable() {
        AtomicInteger fallbackCalls = new AtomicInteger();
        AiGateway primary = request -> {
            throw new RetryableAiException("temporary", new RuntimeException());
        };
        AiGateway fallback = request -> {
            fallbackCalls.incrementAndGet();
            return "fallback";
        };

        FallbackAiGateway gateway = new FallbackAiGateway(primary, fallback, true);

        String result = gateway.generate(new AiRequest("system", "hello", List.of()));

        assertThat(result).isEqualTo("fallback");
        assertThat(fallbackCalls).hasValue(1);
    }
}
