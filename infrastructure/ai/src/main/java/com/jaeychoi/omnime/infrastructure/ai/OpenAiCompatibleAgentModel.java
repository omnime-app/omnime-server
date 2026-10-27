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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;
import com.jaeychoi.omnime.domain.assistant.AgentUsage;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

import lombok.extern.slf4j.Slf4j;

/**
 * 에이전트의 모델 부르기를 OpenAI 호환 {@code /chat/completions}의 도구 호출(tools / tool_calls)로 옮긴다. OpenRouter와 OpenAI
 * 직접이 같은 모양이다.
 *
 * <ul>
 *   <li>지시문 → system, 대화 줄 → user / assistant(+tool_calls) / tool. 지시문과 도구 목록이 늘 맨 앞에 같은 차례로 가서
 *       제공자의 접두어 캐시를 탄다
 *   <li>모델이 준 도구 입력이 JSON이 아니면 글 그대로 넘긴다 — 관문이 "객체가 아님"으로 돌려보내 모델이 고쳐 다시 부른다
 *   <li><b>제공자의 오류 본문을 예외에 싣지 않는다.</b> 그 글이 작업의 last_error와 알림으로 그대로 가던 자리였다(G6)
 * </ul>
 */
@Slf4j
final class OpenAiCompatibleAgentModel implements AgentModel {

    private final RestClient client;
    private final AiProperties.Provider provider;
    private final String providerName;
    private final Function<String, List<String>> modelsFor;
    private final Function<String, Integer> maxOutputTokensFor;
    private final ObjectMapper json;

    OpenAiCompatibleAgentModel(
            RestClient.Builder builder,
            AiProperties.Provider provider,
            String providerName,
            Function<String, List<String>> modelsFor,
            Function<String, Integer> maxOutputTokensFor,
            ObjectMapper json) {
        this.client = builder.baseUrl(provider.baseUrl()).build();
        this.provider = provider;
        this.providerName = providerName;
        this.modelsFor = modelsFor;
        this.maxOutputTokensFor = maxOutputTokensFor;
        this.json = json;
    }

    @Override
    public AgentModelReply next(AgentModelRequest request) {
        if (!StringUtils.hasText(provider.apiKey())) {
            throw new IllegalStateException(providerName + " API key is not configured");
        }
        List<String> models = modelsFor.apply(request.agentKey());
        try {
            JsonNode response = client.post()
                    .uri("/chat/completions")
                    .header("Authorization", "Bearer " + provider.apiKey())
                    .body(payload(request, models))
                    .retrieve()
                    .body(JsonNode.class);
            return replyOf(response, models);
        } catch (ResourceAccessException failure) {
            throw new RetryableAiException(providerName + " connection failed", failure);
        } catch (RestClientResponseException failure) {
            if (isRetryable(failure.getStatusCode())) {
                throw new RetryableAiException(
                        providerName + " temporarily unavailable: "
                                + failure.getStatusCode().value(),
                        null);
            }
            throw new IllegalStateException(providerName + " rejected the request: "
                    + failure.getStatusCode().value());
        }
    }

    Map<String, Object> payload(AgentModelRequest request, List<String> models) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (models.size() > 1) {
            body.put("models", models);
        } else {
            body.put("model", models.getFirst());
        }
        body.put("temperature", 0);
        body.put("max_tokens", maxOutputTokensFor.apply(request.agentKey()));
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", request.systemPrompt()));
        request.messages().forEach(message -> messages.add(messageOf(message)));
        body.put("messages", messages);
        if (!request.tools().isEmpty()) {
            body.put("tools", request.tools().stream().map(this::toolOf).toList());
        }
        return body;
    }

    private Map<String, Object> messageOf(AgentMessage message) {
        Map<String, Object> line = new LinkedHashMap<>();
        switch (message.role()) {
            case USER -> {
                line.put("role", "user");
                line.put("content", message.text());
            }
            case ASSISTANT -> {
                line.put("role", "assistant");
                line.put(
                        "content",
                        message.text().isEmpty() && !message.toolCalls().isEmpty() ? null : message.text());
                if (!message.toolCalls().isEmpty()) {
                    line.put(
                            "tool_calls",
                            message.toolCalls().stream().map(this::callOf).toList());
                }
            }
            case TOOL -> {
                line.put("role", "tool");
                line.put("tool_call_id", message.toolCallId().orElseThrow());
                line.put("content", message.text());
            }
        }
        return line;
    }

    private Map<String, Object> callOf(ToolCall call) {
        return Map.of(
                "id", call.id(),
                "type", "function",
                "function", Map.of("name", call.name(), "arguments", argumentsText(call.arguments())));
    }

    private Map<String, Object> toolOf(ToolSpec spec) {
        return Map.of(
                "type",
                "function",
                "function",
                Map.of("name", spec.name(), "description", spec.description(), "parameters", spec.inputSchema(json)));
    }

    AgentModelReply replyOf(JsonNode response, List<String> models) {
        if (response == null
                || !response.path("choices").isArray()
                || response.path("choices").isEmpty()) {
            throw new IllegalStateException(providerName + " returned no choices");
        }
        JsonNode message = response.path("choices").get(0).path("message");
        List<ToolCall> calls = new ArrayList<>();
        for (JsonNode call : message.path("tool_calls")) {
            calls.add(new ToolCall(
                    call.path("id").asText(),
                    call.path("function").path("name").asText(),
                    argumentsOf(call.path("function").path("arguments").asText(""))));
        }
        String model = response.hasNonNull("model") ? response.get("model").asText() : models.getFirst();
        return new AgentModelReply(message.path("content").asText(""), calls, model, usageOf(response.path("usage")));
    }

    private JsonNode argumentsOf(String text) {
        if (text.isBlank()) {
            return json.createObjectNode();
        }
        try {
            return json.readTree(text);
        } catch (JsonProcessingException unreadable) {
            return TextNode.valueOf(text);
        }
    }

    private String argumentsText(JsonNode arguments) {
        try {
            return arguments.isTextual() ? arguments.asText() : json.writeValueAsString(arguments);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("tool arguments could not be written", failure);
        }
    }

    private static AgentUsage usageOf(JsonNode usage) {
        if (!usage.isObject()) {
            return AgentUsage.unreported();
        }
        JsonNode cost = usage.path("cost");
        return new AgentUsage(
                usage.path("prompt_tokens").asInt(0),
                usage.path("completion_tokens").asInt(0),
                usage.path("prompt_tokens_details").path("cached_tokens").asInt(0),
                cost.isNumber(),
                cost.isNumber() ? new BigDecimal(cost.asText()) : BigDecimal.ZERO);
    }

    private static boolean isRetryable(HttpStatusCode status) {
        int value = status.value();
        return value == 408 || value == 409 || value == 429 || value >= 500;
    }
}
