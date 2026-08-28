package com.jaeychoi.omnime.infrastructure.ai;

import com.jaeychoi.omnime.domain.interpretation.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.AiRequest;

import lombok.extern.slf4j.Slf4j;

@Slf4j
final class FallbackAiGateway implements AiGateway {

    private final AiGateway primary;
    private final AiGateway fallback;
    private final boolean fallbackEnabled;

    FallbackAiGateway(AiGateway primary, AiGateway fallback, boolean fallbackEnabled) {
        this.primary = primary;
        this.fallback = fallback;
        this.fallbackEnabled = fallbackEnabled;
    }

    @Override
    public String generate(AiRequest request) {
        try {
            return primary.generate(request);
        } catch (RetryableAiException primaryFailure) {
            if (!fallbackEnabled) throw primaryFailure;
            log.warn("Primary AI provider failed; falling back to secondary provider: {}", primaryFailure.getMessage());
            return fallback.generate(request);
        }
    }
}
