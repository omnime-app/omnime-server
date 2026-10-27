package com.jaeychoi.omnime.infrastructure.ai;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.springframework.http.HttpStatusCode;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;

import lombok.extern.slf4j.Slf4j;

@Slf4j
final class OpenAiCompatibleClient implements AiGateway {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final RestClient client;
    private final AiProperties.Provider provider;
    private final String providerName;
    /** 지시문마다의 모델 목록. 앞이 1순위다. */
    private final Function<AiTask, List<String>> modelsFor;
    /** 지시문마다의 답 최대 길이. */
    private final Function<AiTask, Integer> maxOutputTokensFor;

    OpenAiCompatibleClient(RestClient.Builder builder, AiProperties.Provider provider, String providerName) {
        this(
                builder,
                provider,
                providerName,
                task -> List.of(provider.model()),
                task -> provider.maxOutputTokensOrDefault());
    }

    OpenAiCompatibleClient(
            RestClient.Builder builder,
            AiProperties.Provider provider,
            String providerName,
            Function<AiTask, List<String>> modelsFor) {
        this(builder, provider, providerName, modelsFor, task -> provider.maxOutputTokensOrDefault());
    }

    OpenAiCompatibleClient(
            RestClient.Builder builder,
            AiProperties.Provider provider,
            String providerName,
            Function<AiTask, List<String>> modelsFor,
            Function<AiTask, Integer> maxOutputTokensFor) {
        this.provider = provider;
        this.providerName = providerName;
        this.modelsFor = modelsFor;
        this.maxOutputTokensFor = maxOutputTokensFor;
        this.client = builder.baseUrl(provider.baseUrl()).build();
    }

    @Override
    public AiResponse generate(AiRequest request) {
        if (!StringUtils.hasText(provider.apiKey())) {
            throw new IllegalStateException(providerName + " API key is not configured");
        }

        List<String> models = modelsFor.apply(request.task());
        AiResponse first = call(request, models);
        List<String> rest = modelsAfter(first.model(), models);
        if (isJsonObject(first.content()) || rest.isEmpty()) {
            return first;
        }
        // **JSON을 못 읽으면 다음 모델로 한 번 더.** OpenRouter에게는 답이 온 것이라 성공이고, 목록의 다음 모델로 넘어가지
        // 않는다(2026-09-28 시험에서 gemini가 JSON을 깨뜨린 적이 있다). 두 번 모두 청구되므로 사용량을 합친다.
        log.warn("{} answered with unreadable JSON from {}; asking the next model", providerName, first.model());
        AiResponse second = call(request, rest);
        return new AiResponse(second.content(), second.model(), first.usage().plus(second.usage()));
    }

    private AiResponse call(AiRequest request, List<String> models) {
        try {
            Map<String, Object> response = client.post()
                    .uri("/chat/completions")
                    .header("Authorization", "Bearer " + provider.apiKey())
                    .body(payload(request, models))
                    .retrieve()
                    .body(Map.class);
            return new AiResponse(extractContent(response), extractModel(response, models), extractUsage(response));
        } catch (ResourceAccessException e) {
            throw new RetryableAiException(providerName + " connection failed", e);
        } catch (RestClientResponseException e) {
            // 제공자의 오류 본문을 예외에 싣지 않고 원인으로도 달지 않는다. 본문에는 보낸 지시문·사용자 글이 되돌아오기도 하는데,
            // 이 예외가 잡의 last_error와 오류 알림으로 그대로 갔다(G6). 상태 코드면 원인을 가르기에 충분하다.
            if (isRetryable(e.getStatusCode())) {
                throw new RetryableAiException(
                        providerName + " temporarily unavailable: "
                                + e.getStatusCode().value(),
                        null);
            }
            throw new IllegalStateException(
                    providerName + " rejected the request: " + e.getStatusCode().value());
        }
    }

    /**
     * 답한 모델 뒤의 목록. 답한 이름이 목록에 없으면(별칭 뒤에서 이름이 바뀐 경우) 1순위가 답한 것으로 본다.
     */
    private static List<String> modelsAfter(String answered, List<String> models) {
        int index = models.indexOf(answered);
        return models.subList(Math.max(index, 0) + 1, models.size());
    }

    /** 지시문이 JSON만 달라고 하므로 JSON 객체인지만 본다. 코드펜스로 감싼 것은 읽는 쪽이 벗긴다. */
    private static boolean isJsonObject(String content) {
        String trimmed = content.strip();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("^```(?:json)?", "")
                    .replaceFirst("```$", "")
                    .strip();
        }
        try {
            return JSON.readTree(trimmed).isObject();
        } catch (JsonProcessingException unreadable) {
            return false;
        }
    }

    private Map<String, Object> payload(AiRequest request, List<String> models) {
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

        Map<String, Object> body = new LinkedHashMap<>();
        // 목록이 둘 이상이면 OpenRouter가 앞 모델이 실패할 때 다음으로 넘긴다. 하나면 지금까지처럼 model 하나다 — models는
        // OpenRouter의 칸이라 OpenAI 직접 호출에는 보내지 않는다(그쪽 목록은 늘 하나다).
        if (models.size() > 1) {
            body.put("models", models);
        } else {
            body.put("model", models.getFirst());
        }
        body.putAll(Map.of(
                "temperature", 0,
                // 없으면 제공자가 모델 최대치로 잡고 그만큼 잔액을 미리 확보한다. 실제 사용량과 무관하게
                // 잔액이 모자라면 402로 거절당한다.
                "max_tokens", maxOutputTokensFor.apply(request.task()),
                // 모델이 답을 ```json 펜스로 감싸는 것을 막는다. 펜스는 출력 토큰을 쓰면서 파싱 실패만
                // 늘린다. 지시문에 "JSON"이라는 낱말이 들어 있어야 하는 제공자가 있어 함께 맞춰 뒀다.
                "response_format", Map.of("type", "json_object"),
                "messages",
                        List.of(
                                Map.of("role", "system", "content", request.systemPrompt()),
                                Map.of("role", "user", "content", content))));
        return body;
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
    private static String extractModel(Map<String, Object> response, List<String> models) {
        Object model = response.get("model");
        return model == null ? models.getFirst() : model.toString();
    }

    /**
     * 그 호출에 든 토큰과 비용. 두 제공자 모두 {@code usage}에 토큰 수를 싣고, OpenRouter는 {@code cost}(달러
     * 크레딧)까지 싣는다 — 따로 요청하지 않아도 모든 응답에 온다(OpenRouter 문서 <i>Usage Accounting</i>).
     *
     * <p><b>읽지 못해도 답은 버리지 않는다.</b> 사용량은 답의 일부가 아니라 장부에 적을 부가 정보라,
     * 칸이 없거나 모양이 달라도 해석은 그대로 쓴다. 대신 알려지지 않은 사용량으로 남는다.
     */
    @SuppressWarnings("unchecked")
    private static AiUsage extractUsage(Map<String, Object> response) {
        if (!(response.get("usage") instanceof Map<?, ?> raw)) {
            return AiUsage.unreported();
        }
        Map<String, Object> usage = (Map<String, Object>) raw;
        Object cost = usage.get("cost");
        return new AiUsage(
                intOf(usage.get("prompt_tokens")),
                intOf(usage.get("completion_tokens")),
                intOf(nested(usage, "prompt_tokens_details", "cached_tokens")),
                intOf(nested(usage, "completion_tokens_details", "reasoning_tokens")),
                cost instanceof Number,
                cost instanceof Number number ? new BigDecimal(number.toString()) : BigDecimal.ZERO);
    }

    private static Object nested(Map<String, Object> usage, String details, String field) {
        return usage.get(details) instanceof Map<?, ?> inner ? inner.get(field) : null;
    }

    private static int intOf(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    private boolean isRetryable(HttpStatusCode status) {
        int value = status.value();
        return value == 408 || value == 409 || value == 429 || value >= 500;
    }
}
