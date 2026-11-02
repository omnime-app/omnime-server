package com.jaeychoi.omnime.infrastructure.ai;

import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    private final Function<String, Optional<String>> reasoningEffortFor;
    /** OpenRouter에만 — 입력을 저장하지 않는 끝점으로만 보낸다. OpenAI 직접은 이 칸을 모른다. */
    private final boolean dataCollectionDenied;
    /**
     * OpenAI 직접인가. 칸 이름이 OpenRouter와 다르다 — 추론 수준은 {@code reasoning_effort}, 답 길이는 {@code max_completion_tokens}
     * ({@code max_tokens}는 폐기됐다). 그리고 OpenAI Chat Completions는 GPT-6 계열에서 <b>추론 수준이 {@code none}일 때만 도구 호출</b>을
     * 받는다(모델 문서, 2026-10-27 확인) — 에이전트는 늘 도구를 주므로 직접 부를 때는 {@code none}으로 보낸다.
     */
    private final boolean openAiDirect;

    private final ObjectMapper json;

    OpenAiCompatibleAgentModel(
            RestClient.Builder builder,
            AiProperties.Provider provider,
            String providerName,
            Function<String, List<String>> modelsFor,
            Function<String, Integer> maxOutputTokensFor,
            Function<String, Optional<String>> reasoningEffortFor,
            boolean dataCollectionDenied,
            ObjectMapper json) {
        this(
                builder,
                provider,
                providerName,
                modelsFor,
                maxOutputTokensFor,
                reasoningEffortFor,
                dataCollectionDenied,
                false,
                json);
    }

    /** OpenAI 직접(보조). 모델은 하나이고, 입력 저장 거부 칸은 없다. */
    static OpenAiCompatibleAgentModel openAiDirect(
            RestClient.Builder builder,
            AiProperties.Provider provider,
            Function<String, Integer> maxOutputTokensFor,
            ObjectMapper json) {
        return new OpenAiCompatibleAgentModel(
                builder,
                provider,
                "OpenAI",
                agent -> List.of(provider.model()),
                maxOutputTokensFor,
                agent -> Optional.of("none"),
                false,
                true,
                json);
    }

    private OpenAiCompatibleAgentModel(
            RestClient.Builder builder,
            AiProperties.Provider provider,
            String providerName,
            Function<String, List<String>> modelsFor,
            Function<String, Integer> maxOutputTokensFor,
            Function<String, Optional<String>> reasoningEffortFor,
            boolean dataCollectionDenied,
            boolean openAiDirect,
            ObjectMapper json) {
        this.client = builder.baseUrl(provider.baseUrl()).build();
        this.provider = provider;
        this.providerName = providerName;
        this.modelsFor = modelsFor;
        this.maxOutputTokensFor = maxOutputTokensFor;
        this.reasoningEffortFor = reasoningEffortFor;
        this.dataCollectionDenied = dataCollectionDenied;
        this.openAiDirect = openAiDirect;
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
        // 추론이 늘 켜진 모델(GPT-6·Claude 5.5)은 temperature를 받지 않는다. 추론 수준을 정한 에이전트는 그것만 보낸다.
        Optional<String> effort = reasoningEffortFor.apply(request.agentKey());
        if (effort.isPresent() && openAiDirect) {
            body.put("reasoning_effort", effort.get());
        } else if (effort.isPresent()) {
            body.put("reasoning", Map.of("effort", effort.get()));
        } else {
            body.put("temperature", 0);
        }
        body.put(openAiDirect ? "max_completion_tokens" : "max_tokens", maxOutputTokensFor.apply(request.agentKey()));
        if (dataCollectionDenied) {
            body.put("provider", Map.of("data_collection", "deny"));
        }
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(systemOf(request.systemPrompt(), models));
        int lastUser = -1;
        for (int i = 0; i < request.messages().size(); i++) {
            if (request.messages().get(i).role() == AgentMessage.Role.USER) {
                lastUser = i;
            }
        }
        for (int i = 0; i < request.messages().size(); i++) {
            messages.add(messageOf(request.messages().get(i), i == lastUser ? request.images() : List.of()));
        }
        body.put("messages", messages);
        if (!request.tools().isEmpty()) {
            body.put("tools", request.tools().stream().map(this::toolOf).toList());
            if (request.answerOnly()) {
                // 상한 앞 마지막 부르기 — 도구 정의는 두고(앞 줄의 호출을 읽고 캐시도 맞게) 고르기만 끈다. 말로 답한다.
                body.put("tool_choice", "none");
            }
        }
        return body;
    }

    /**
     * Anthropic 모델은 캐시할 자리를 직접 표시해야 캐시가 붙는다(실측: 표시 전 0%, 뒤 87%). 지시문 끝에 표시를 단다 — 지시문과 그
     * 앞의 도구 정의가 캐시된다. 목록에 Anthropic이 없으면 지금처럼 글 그대로다(다른 제공자는 앞부분을 알아서 캐시한다).
     */
    private static Map<String, Object> systemOf(String prompt, List<String> models) {
        if (models.stream().noneMatch(model -> model.startsWith("anthropic/"))) {
            return Map.of("role", "system", "content", prompt);
        }
        return Map.of(
                "role",
                "system",
                "content",
                List.of(Map.of("type", "text", "text", prompt, "cache_control", Map.of("type", "ephemeral"))));
    }

    /**
     * @param images 이 말에 붙일 사진 — 이번 턴의 사람 말에만 온다. 해석 길과 같은 모양·같은 {@code detail}이다(휴대폰 사진 한 장이
     *     auto로 765토큰, low로 85토큰). 사진마다 앞에 글 조각 {@code photo N}을 둔다(2026-11-02)
     */
    private Map<String, Object> messageOf(AgentMessage message, List<URI> images) {
        Map<String, Object> line = new LinkedHashMap<>();
        switch (message.role()) {
            case USER -> {
                line.put("role", "user");
                if (images.isEmpty()) {
                    line.put("content", message.text());
                } else {
                    List<Map<String, Object>> content = new ArrayList<>();
                    if (!message.text().isBlank()) {
                        content.add(Map.of("type", "text", "text", message.text()));
                    }
                    // 사진마다 앞에 "photo N"(올린 차례, 1부터) — 사람이 "2번 사진"으로 가리킬 수 있고, 앱 칩의 "사진 1·2"와 같은 차례다.
                    for (int i = 0; i < images.size(); i++) {
                        content.add(Map.of("type", "text", "text", "photo " + (i + 1)));
                        content.add(Map.of(
                                "type",
                                "image_url",
                                "image_url",
                                Map.of("url", images.get(i).toString(), "detail", provider.imageDetailOrDefault())));
                    }
                    line.put("content", content);
                }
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
