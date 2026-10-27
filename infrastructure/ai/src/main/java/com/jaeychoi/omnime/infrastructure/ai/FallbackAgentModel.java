package com.jaeychoi.omnime.infrastructure.ai;

import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 주 제공자(OpenRouter)가 닿지 않을 때만 보조(OpenAI 직접)로 한 번 더. 해석 길의 {@link FallbackAiGateway}와 같은 규칙이다. */
@Slf4j
@RequiredArgsConstructor
final class FallbackAgentModel implements AgentModel {
    private final AgentModel primary;
    private final AgentModel fallback;
    private final boolean fallbackEnabled;

    @Override
    public AgentModelReply next(AgentModelRequest request) {
        try {
            return primary.next(request);
        } catch (RetryableAiException unavailable) {
            if (!fallbackEnabled) {
                throw unavailable;
            }
            log.warn("primary agent model unavailable, using the fallback: {}", unavailable.getMessage());
            return fallback.next(request);
        }
    }
}
