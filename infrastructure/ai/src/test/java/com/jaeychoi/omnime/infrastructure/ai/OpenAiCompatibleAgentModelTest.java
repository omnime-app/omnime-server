package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

/** 에이전트 한 번 부르기가 제공자의 도구 호출 모양으로 오가는지 — 나가는 줄의 차례, 도구 정의, 돌아온 부탁과 사용량. */
class OpenAiCompatibleAgentModelTest {
    private static final String BASE_URL = "https://provider.example/v1";
    private final ObjectMapper json = new ObjectMapper();
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final OpenAiCompatibleAgentModel model = model(List.of("model-a", "model-b"), Optional.empty(), false);

    private OpenAiCompatibleAgentModel model(List<String> models, Optional<String> effort, boolean denyDataCollection) {
        return new OpenAiCompatibleAgentModel(
                builder,
                new AiProperties.Provider(BASE_URL, "key-1", "openai/gpt-4.1-mini", true, null, null, null),
                "OpenRouter",
                agent -> models,
                agent -> 400,
                agent -> effort,
                denyDataCollection,
                json);
    }

    private AgentModelRequest request() throws Exception {
        ToolCall call = new ToolCall(
                "call-1", "list_schedules", json.readTree("{\"from\":\"2026-11-02\",\"to\":\"2026-11-08\"}"));
        return new AgentModelRequest(
                "guide",
                "you are Omnime",
                List.of(
                        AgentMessage.user("다음 주 저녁 비어?"),
                        AgentMessage.assistant("", List.of(call)),
                        AgentMessage.toolResult("call-1", "{\"items\":[]}")),
                List.of(new ToolSpec("list_schedules", "list", List.of(ToolParam.text("from", "day")), "…")),
                AgentPrincipal.of(UUID.randomUUID(), AgentChannel.APP));
    }

    @Test
    void sendsThePromptToolsAndConversationInOrder() throws Exception {
        server.expect(requestTo(BASE_URL + "/chat/completions"))
                .andExpect(jsonPath("$.models[0]").value("model-a"))
                .andExpect(jsonPath("$.max_tokens").value(400))
                .andExpect(jsonPath("$.temperature").value(0))
                .andExpect(jsonPath("$.provider").doesNotExist())
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[1].content").value("다음 주 저녁 비어?"))
                .andExpect(jsonPath("$.messages[2].tool_calls[0].function.name").value("list_schedules"))
                .andExpect(jsonPath("$.messages[2].tool_calls[0].function.arguments")
                        .value("{\"from\":\"2026-11-02\",\"to\":\"2026-11-08\"}"))
                .andExpect(jsonPath("$.messages[3].role").value("tool"))
                .andExpect(jsonPath("$.messages[3].tool_call_id").value("call-1"))
                .andExpect(jsonPath("$.tools[0].function.parameters.additionalProperties")
                        .value(false))
                .andRespond(withSuccess(
                        """
                        {"model":"model-a","choices":[{"message":{"content":"화요일이 비어 있어요."}}],
                         "usage":{"prompt_tokens":900,"completion_tokens":20,"prompt_tokens_details":{"cached_tokens":800},"cost":0.0004}}
                        """,
                        MediaType.APPLICATION_JSON));

        AgentModelReply reply = model.next(request());

        assertThat(reply.hasToolCalls()).isFalse();
        assertThat(reply.text()).isEqualTo("화요일이 비어 있어요.");
        assertThat(reply.usage().cachedTokens()).isEqualTo(800);
        assertThat(reply.usage().costKnown()).isTrue();
        server.verify();
    }

    /** OpenAI 직접(보조)은 칸 이름이 다르고, 도구 호출을 받도록 추론 수준을 none으로 보낸다. 입력 저장 거부 칸은 없다. */
    @Test
    void theDirectOpenAiFallbackUsesItsOwnFieldNamesAndNoReasoning() throws Exception {
        OpenAiCompatibleAgentModel direct = OpenAiCompatibleAgentModel.openAiDirect(
                builder,
                new AiProperties.Provider(BASE_URL, "key-1", "gpt-6-luna", true, null, null, null),
                agent -> 400,
                json);
        server.expect(requestTo(BASE_URL + "/chat/completions"))
                .andExpect(jsonPath("$.model").value("gpt-6-luna"))
                .andExpect(jsonPath("$.reasoning_effort").value("none"))
                .andExpect(jsonPath("$.reasoning").doesNotExist())
                .andExpect(jsonPath("$.max_completion_tokens").value(400))
                .andExpect(jsonPath("$.max_tokens").doesNotExist())
                .andExpect(jsonPath("$.provider").doesNotExist())
                .andRespond(withSuccess(
                        "{\"model\":\"gpt-6-luna\",\"choices\":[{\"message\":{\"content\":\"네\"}}]}",
                        MediaType.APPLICATION_JSON));

        direct.next(request());

        server.verify();
    }

    /**
     * 사진은 이번 턴의 사람 말에만 붙는다 — 앞 턴의 말은 글 그대로다(앞 턴 사진의 주소는 이미 만료됐다). 사진마다 앞에 "photo N"이 붙는다(올린
     * 차례) — 사람이 "2번 사진"으로 가리킬 수 있게.
     */
    @Test
    void attachesThisTurnsPhotosNumberedToTheLastUserMessageOnly() throws Exception {
        AgentModelRequest withPhoto = new AgentModelRequest(
                "guide",
                "you are Omnime",
                List.of(
                        AgentMessage.user("어제 말한 거"),
                        AgentMessage.assistant("네.", List.of()),
                        AgentMessage.user("이 사진 일정 넣어 줘\n(photos attached: 2)")),
                List.of(),
                AgentPrincipal.of(UUID.randomUUID(), AgentChannel.APP),
                List.of(
                        java.net.URI.create("https://assets.example/p1.jpg"),
                        java.net.URI.create("https://assets.example/p2.jpg")));
        server.expect(requestTo(BASE_URL + "/chat/completions"))
                .andExpect(jsonPath("$.messages[1].content").value("어제 말한 거"))
                .andExpect(jsonPath("$.messages[3].content[0].text").value("이 사진 일정 넣어 줘\n(photos attached: 2)"))
                .andExpect(jsonPath("$.messages[3].content[1].text").value("photo 1"))
                .andExpect(jsonPath("$.messages[3].content[2].type").value("image_url"))
                .andExpect(jsonPath("$.messages[3].content[2].image_url.url").value("https://assets.example/p1.jpg"))
                .andExpect(jsonPath("$.messages[3].content[3].text").value("photo 2"))
                .andExpect(jsonPath("$.messages[3].content[4].image_url.url").value("https://assets.example/p2.jpg"))
                .andExpect(jsonPath("$.messages[3].content.length()").value(5))
                .andRespond(withSuccess(
                        "{\"model\":\"model-a\",\"choices\":[{\"message\":{\"content\":\"네\"}}]}",
                        MediaType.APPLICATION_JSON));

        model.next(withPhoto);

        server.verify();
    }

    /** 추론이 늘 켜진 모델(GPT-6 Luna)은 temperature를 받지 않는다 — 추론 수준만 보낸다. 입력을 저장하지 않는 끝점으로만. */
    @Test
    void sendsTheReasoningEffortInsteadOfTemperatureAndAsksForNoDataCollection() throws Exception {
        OpenAiCompatibleAgentModel luna = model(List.of("openai/gpt-6-luna"), Optional.of("low"), true);
        server.expect(requestTo(BASE_URL + "/chat/completions"))
                .andExpect(jsonPath("$.model").value("openai/gpt-6-luna"))
                .andExpect(jsonPath("$.reasoning.effort").value("low"))
                .andExpect(jsonPath("$.temperature").doesNotExist())
                .andExpect(jsonPath("$.provider.data_collection").value("deny"))
                .andExpect(jsonPath("$.messages[0].content").value("you are Omnime"))
                .andRespond(
                        withSuccess("{\"choices\":[{\"message\":{\"content\":\"네\"}}]}", MediaType.APPLICATION_JSON));

        luna.next(request());

        server.verify();
    }

    /** Anthropic 모델이 목록에 있으면 지시문 끝에 캐시 표시를 단다 — 없으면 캐시가 붙지 않는다(실측 0% → 87%). */
    @Test
    void marksThePromptForCachingWhenAnAnthropicModelMayAnswer() throws Exception {
        OpenAiCompatibleAgentModel withFallback =
                model(List.of("openai/gpt-6-luna", "anthropic/claude-haiku-5.5"), Optional.of("low"), true);
        server.expect(requestTo(BASE_URL + "/chat/completions"))
                .andExpect(jsonPath("$.models[1]").value("anthropic/claude-haiku-5.5"))
                .andExpect(jsonPath("$.messages[0].content[0].text").value("you are Omnime"))
                .andExpect(
                        jsonPath("$.messages[0].content[0].cache_control.type").value("ephemeral"))
                .andRespond(
                        withSuccess("{\"choices\":[{\"message\":{\"content\":\"네\"}}]}", MediaType.APPLICATION_JSON));

        withFallback.next(request());

        server.verify();
    }

    @Test
    void readsToolCallsAndPassesUnreadableArgumentsOnAsText() throws Exception {
        server.expect(requestTo(BASE_URL + "/chat/completions"))
                .andRespond(withSuccess(
                        """
                        {"choices":[{"message":{"content":null,"tool_calls":[
                          {"id":"c1","type":"function","function":{"name":"find_free_time","arguments":"{\\"from\\":\\"2026-11-02\\"}"}},
                          {"id":"c2","type":"function","function":{"name":"list_holidays","arguments":"not json"}}]}}]}
                        """,
                        MediaType.APPLICATION_JSON));

        AgentModelReply reply = model.next(request());

        assertThat(reply.toolCalls()).extracting(ToolCall::name).containsExactly("find_free_time", "list_holidays");
        assertThat(reply.toolCalls().get(0).arguments().get("from").asText()).isEqualTo("2026-11-02");
        assertThat(reply.toolCalls().get(1).arguments().isTextual()).isTrue();
        assertThat(reply.model()).isEqualTo("model-a");
    }

    @Test
    void neverCarriesTheProvidersErrorBodyIntoTheException() {
        server.expect(requestTo(BASE_URL + "/chat/completions"))
                .andRespond(withBadRequest().body("{\"error\":\"secret prompt echoed back: 치과\"}"));

        assertThatThrownBy(() -> model.next(request()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("OpenRouter rejected the request: 400")
                .hasNoCause();
    }
}
