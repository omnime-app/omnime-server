package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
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
    private final OpenAiCompatibleAgentModel model = new OpenAiCompatibleAgentModel(
            builder,
            new AiProperties.Provider(BASE_URL, "key-1", "openai/gpt-4.1-mini", true, null, null, null, null),
            "OpenRouter",
            agent -> List.of("model-a", "model-b"),
            agent -> 400,
            json);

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
