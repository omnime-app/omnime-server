package com.jaeychoi.omnime.infrastructure.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatusCode;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;

final class OpenAiCompatibleClient implements AiGateway {

    private final RestClient client;
    private final AiProperties.Provider provider;
    private final String providerName;

    OpenAiCompatibleClient(RestClient.Builder builder, AiProperties.Provider provider, String providerName) {
        this.provider = provider;
        this.providerName = providerName;
        this.client = builder.baseUrl(provider.baseUrl()).build();
    }

    @Override
    public String generate(AiRequest request) {
        if (!StringUtils.hasText(provider.apiKey())) {
            throw new IllegalStateException(providerName + " API key is not configured");
        }

        try {
            Map<String, Object> response = client.post()
                    .uri("/chat/completions")
                    .header("Authorization", "Bearer " + provider.apiKey())
                    .body(payload(request))
                    .retrieve()
                    .body(Map.class);
            return extractContent(response);
        } catch (ResourceAccessException e) {
            throw new RetryableAiException(providerName + " connection failed", e);
        } catch (RestClientResponseException e) {
            if (isRetryable(e.getStatusCode())) {
                throw new RetryableAiException(providerName + " temporarily unavailable", e);
            }
            throw e;
        }
    }

    private Map<String, Object> payload(AiRequest request) {
        List<Map<String, Object>> content = new ArrayList<>();
        content.add(Map.of("type", "text", "text", request.text()));
        request.imageUrls()
                .forEach(uri -> content.add(Map.of("type", "image_url", "image_url", Map.of("url", uri.toString()))));

        return Map.of(
                "model", provider.model(),
                "temperature", 0,
                // 없으면 제공자가 모델 최대치로 잡고 그만큼 잔액을 미리 확보한다. 실제 사용량과 무관하게
                // 잔액이 모자라면 402로 거절당한다.
                "max_tokens", provider.maxOutputTokensOrDefault(),
                "messages",
                        List.of(
                                Map.of("role", "system", "content", request.systemPrompt()),
                                Map.of("role", "user", "content", content)));
    }

    @SuppressWarnings("unchecked")
    private String extractContent(Map<String, Object> response) {
        if (response == null) throw new IllegalStateException(providerName + " returned an empty response");
        List<Map<String, Object>> choices = (List<Map<String, Object>>) response.get("choices");
        if (choices == null || choices.isEmpty())
            throw new IllegalStateException(providerName + " returned no choices");
        Map<String, Object> message = (Map<String, Object>) choices.getFirst().get("message");
        Object content = message.get("content");
        if (content == null) throw new IllegalStateException(providerName + " returned no content");
        return content.toString();
    }

    private boolean isRetryable(HttpStatusCode status) {
        int value = status.value();
        return value == 408 || value == 409 || value == 429 || value >= 500;
    }
}
