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
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;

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
    public AiResponse generate(AiRequest request) {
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
            return new AiResponse(extractContent(response), extractModel(response));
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
        // 이미지만 올리는 흐름이 있어 텍스트가 없을 수 있다. Map.of는 null 값에서 NPE라 비어 있으면
        // 파트 자체를 넣지 않는다.
        if (StringUtils.hasText(request.text())) {
            content.add(Map.of("type", "text", "text", request.text()));
        }
        request.imageUrls()
                .forEach(uri -> content.add(Map.of(
                        "type",
                        "image_url",
                        "image_url",
                        // detail을 보내지 않으면 제공자가 auto로 보고 원본 해상도만큼 타일을 쪼갠다 —
                        // 휴대폰 사진 한 장이 입력 765토큰이다. low는 해상도와 무관하게 85토큰 고정이고,
                        // 대신 512x512로 줄이므로 작고 빽빽한 글씨는 놓칠 수 있다.
                        Map.of("url", uri.toString(), "detail", provider.imageDetailOrDefault()))));

        return Map.of(
                "model", provider.model(),
                "temperature", 0,
                // 없으면 제공자가 모델 최대치로 잡고 그만큼 잔액을 미리 확보한다. 실제 사용량과 무관하게
                // 잔액이 모자라면 402로 거절당한다.
                "max_tokens", provider.maxOutputTokensOrDefault(),
                // 모델이 답을 ```json 펜스로 감싸는 것을 막는다. 펜스는 출력 토큰을 쓰면서 파싱 실패만
                // 늘린다. 지시문에 "JSON"이라는 낱말이 들어 있어야 하는 제공자가 있어 함께 맞춰 뒀다.
                "response_format", Map.of("type", "json_object"),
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

    /**
     * 실제로 답한 모델의 이름. 라우팅 때문에 설정에 적어 둔 별칭과 다를 수 있어 응답이 말한 이름을
     * 먼저 쓰고, 제공자가 그 필드를 빼고 주면 설정값으로 돌아간다.
     */
    private String extractModel(Map<String, Object> response) {
        Object model = response.get("model");
        return model == null ? provider.model() : model.toString();
    }

    private boolean isRetryable(HttpStatusCode status) {
        int value = status.value();
        return value == 408 || value == 409 || value == 429 || value >= 500;
    }
}
