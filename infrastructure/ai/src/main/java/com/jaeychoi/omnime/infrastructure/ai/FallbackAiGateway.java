package com.jaeychoi.omnime.infrastructure.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jaeychoi.omnime.domain.interpretation.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.AiRequest;

final class FallbackAiGateway implements AiGateway {

    private static final Logger log = LoggerFactory.getLogger(FallbackAiGateway.class);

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
