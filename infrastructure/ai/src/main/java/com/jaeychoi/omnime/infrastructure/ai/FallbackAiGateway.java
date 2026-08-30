package com.jaeychoi.omnime.infrastructure.ai;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class FallbackAiGateway implements AiGateway {

    private final AiGateway primary;
    private final AiGateway fallback;
    private final boolean fallbackEnabled;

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
