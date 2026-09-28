package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.node.TextNode;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;

/**
 * 제공자에게 실제로 나가는 본문의 계약. 여기서 고정하는 세 가지는 전부 <b>토큰 비용</b>이다.
 *
 * <ul>
 *   <li>{@code image_url.detail} — 보내지 않으면 auto가 되어 사진 한 장이 입력 765토큰이다. low는 85다
 *   <li>{@code response_format} — 없으면 모델이 답을 ```json 펜스로 감싸 출력 토큰을 더 쓴다
 *   <li>{@code max_tokens} — 보내지 않으면 제공자가 모델 최대치만큼 잔액을 예약하고 402로 거절한다
 * </ul>
 */
class OpenAiCompatibleClientTest {

    private static final String BASE_URL = "https://provider.example/v1";
    private static final String COMPLETIONS_URL = BASE_URL + "/chat/completions";
    private static final URI IMAGE = URI.create("https://assets.example/poster.png");
    private static final String GEMINI = "google/gemini-2.5-flash-lite";
    private static final String MINI = "openai/gpt-4.1-mini";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();

    @Test
    void sendsImagesAtLowDetailByDefault() {
        OpenAiCompatibleClient client = client(null);
        expectPayload()
                .andExpect(jsonPath("$.messages[1].content[1].type").value("image_url"))
                .andExpect(jsonPath("$.messages[1].content[1].image_url.url").value(IMAGE.toString()))
                .andExpect(jsonPath("$.messages[1].content[1].image_url.detail").value("low"))
                .andRespond(withSuccess(completion("{}"), MediaType.APPLICATION_JSON));

        client.generate(new AiRequest("system", "이 포스터 일정 넣어줘", List.of(IMAGE)));

        server.verify();
    }

    /** 빽빽한 글씨를 놓치는 입력이 실제로 문제가 되면 제공자별로 올릴 수 있어야 한다. */
    @Test
    void honoursAConfiguredImageDetail() {
        OpenAiCompatibleClient client = client("high");
        expectPayload()
                .andExpect(jsonPath("$.messages[1].content[1].image_url.detail").value("high"))
                .andRespond(withSuccess(completion("{}"), MediaType.APPLICATION_JSON));

        client.generate(new AiRequest("system", "이 포스터 일정 넣어줘", List.of(IMAGE)));

        server.verify();
    }

    @Test
    void asksForAJsonObjectAndCapsTheOutput() {
        OpenAiCompatibleClient client = client(null);
        expectPayload()
                .andExpect(jsonPath("$.response_format.type").value("json_object"))
                .andExpect(jsonPath("$.max_tokens").value(512))
                .andExpect(jsonPath("$.temperature").value(0))
                .andRespond(withSuccess(completion("{}"), MediaType.APPLICATION_JSON));

        client.generate(new AiRequest("system", "내일 3시 미팅", List.of()));

        server.verify();
    }

    /** 스크린샷만 올리는 흐름이 있다. {@code Map.of}는 null 값에서 죽으므로 파트 자체를 넣지 않는다. */
    @Test
    void omitsTheTextPartWhenThereIsNoText() {
        OpenAiCompatibleClient client = client(null);
        expectPayload()
                .andExpect(jsonPath("$.messages[1].content.length()").value(1))
                .andExpect(jsonPath("$.messages[1].content[0].type").value("image_url"))
                .andRespond(withSuccess(completion("{}"), MediaType.APPLICATION_JSON));

        client.generate(new AiRequest("system", null, List.of(IMAGE)));

        server.verify();
    }

    /** 제공자가 펜스 없이 맨 JSON을 돌려줘도 그대로 올라와야 한다. 펜스를 벗기는 일은 도메인이 한다. */
    @Test
    void returnsTheMessageContentAsIs() {
        OpenAiCompatibleClient client = client(null);
        expectPayload().andRespond(withSuccess(completion("{\"title\":\"미팅\"}"), MediaType.APPLICATION_JSON));

        assertThat(client.generate(new AiRequest("system", "내일 3시 미팅", List.of()))
                        .content())
                .isEqualTo("{\"title\":\"미팅\"}");
    }

    /**
     * 잘못 읽힌 해석을 나중에 볼 때 어느 모델의 답인지 알아야 한다. 라우팅 때문에 설정에 적어 둔
     * 별칭과 실제로 답한 모델이 다를 수 있으므로 응답이 말한 이름을 쓴다.
     */
    @Test
    void reportsTheModelThatActuallyAnswered() {
        OpenAiCompatibleClient client = client(null);
        expectPayload()
                .andRespond(withSuccess(
                        """
                        {"model":"openai/gpt-4.1-mini-2025-04-14","choices":[{"message":{"content":"{}"}}]}
                        """,
                        MediaType.APPLICATION_JSON));

        assertThat(client.generate(new AiRequest("system", "내일 3시 미팅", List.of()))
                        .model())
                .isEqualTo("openai/gpt-4.1-mini-2025-04-14");
    }

    /** 제공자가 model을 빼고 주면 설정에 적힌 이름으로 돌아간다. 이름이 비어 버리는 것보다 낫다. */
    @Test
    void fallsBackToTheConfiguredModelNameWhenTheProviderOmitsIt() {
        OpenAiCompatibleClient client = client(null);
        expectPayload().andRespond(withSuccess(completion("{}"), MediaType.APPLICATION_JSON));

        assertThat(client.generate(new AiRequest("system", "내일 3시 미팅", List.of()))
                        .model())
                .isEqualTo("openai/gpt-4.1-mini");
    }

    /** OpenRouter는 모든 응답에 토큰 수와 비용(달러 크레딧)을 싣는다. 장부가 이것을 그대로 쓴다. */
    @Test
    void readsTokensAndTheReportedCost() {
        OpenAiCompatibleClient client = client(null);
        expectPayload()
                .andRespond(withSuccess(
                        """
                        {"model":"google/gemini-2.5-flash-lite","choices":[{"message":{"content":"{}"}}],
                         "usage":{"prompt_tokens":1904,"completion_tokens":62,"cost":0.0003640,
                                  "prompt_tokens_details":{"cached_tokens":1024},
                                  "completion_tokens_details":{"reasoning_tokens":0}}}
                        """,
                        MediaType.APPLICATION_JSON));

        AiUsage usage =
                client.generate(new AiRequest("system", "내일 3시 미팅", List.of())).usage();

        assertThat(usage).isEqualTo(new AiUsage(1904, 62, 1024, 0, true, new BigDecimal("0.000364")));
    }

    /** OpenAI 직접 호출은 비용을 싣지 않는다. 0원으로 적으면 공짜로 보이니 알려지지 않은 것으로 둔다. */
    @Test
    void keepsTheCostUnknownWhenTheProviderDoesNotReportIt() {
        OpenAiCompatibleClient client = client(null);
        expectPayload()
                .andRespond(withSuccess(
                        """
                        {"choices":[{"message":{"content":"{}"}}],"usage":{"prompt_tokens":1900,"completion_tokens":40}}
                        """,
                        MediaType.APPLICATION_JSON));

        AiUsage usage =
                client.generate(new AiRequest("system", "내일 3시 미팅", List.of())).usage();

        assertThat(usage.inputTokens()).isEqualTo(1900);
        assertThat(usage.outputTokens()).isEqualTo(40);
        assertThat(usage.costReported()).isFalse();
    }

    /** 사용량은 답의 일부가 아니다. 칸이 없어도 답은 그대로 쓴다. */
    @Test
    void stillAnswersWhenThereIsNoUsage() {
        OpenAiCompatibleClient client = client(null);
        expectPayload().andRespond(withSuccess(completion("{}"), MediaType.APPLICATION_JSON));

        AiResponse response = client.generate(new AiRequest("system", "내일 3시 미팅", List.of()));

        assertThat(response.content()).isEqualTo("{}");
        assertThat(response.usage()).isEqualTo(AiUsage.unreported());
    }

    /** 목록이 둘 이상이면 OpenRouter의 models로 보낸다. 앞 모델이 실패하면 OpenRouter가 다음으로 넘긴다. */
    @Test
    void sendsTheModelListWhenATaskHasSeveral() {
        OpenAiCompatibleClient client = clientWith(List.of(GEMINI, MINI));
        expectPayload()
                .andExpect(jsonPath("$.models[0]").value(GEMINI))
                .andExpect(jsonPath("$.models[1]").value(MINI))
                .andExpect(jsonPath("$.model").doesNotExist())
                .andRespond(withSuccess(completion("{}"), MediaType.APPLICATION_JSON));

        client.generate(new AiRequest("system", "내일 3시 미팅", List.of()));

        server.verify();
    }

    /** 하나면 지금까지처럼 model 하나다. models는 OpenRouter의 칸이라 OpenAI 직접 호출에 보내지 않는다. */
    @Test
    void sendsASingleModelWhenThereIsOnlyOne() {
        OpenAiCompatibleClient client = clientWith(List.of(MINI));
        expectPayload()
                .andExpect(jsonPath("$.model").value(MINI))
                .andExpect(jsonPath("$.models").doesNotExist())
                .andRespond(withSuccess(completion("{}"), MediaType.APPLICATION_JSON));

        client.generate(new AiRequest("system", "내일 3시 미팅", List.of()));

        server.verify();
    }

    /** 지시문마다 목록이 다르다. */
    @Test
    void picksTheListOfTheTask() {
        OpenAiCompatibleClient client = new OpenAiCompatibleClient(
                builder,
                provider(null),
                "Provider",
                task -> task == AiTask.SPLIT_STEPS ? List.of(GEMINI) : List.of(MINI));
        expectPayload()
                .andExpect(jsonPath("$.model").value(GEMINI))
                .andRespond(withSuccess(completion("{}"), MediaType.APPLICATION_JSON));

        client.generate(new AiRequest(
                "system", "초안, 검토", List.of(), new AiCaller(UUID.randomUUID(), "steps"), AiTask.SPLIT_STEPS));

        server.verify();
    }

    /**
     * 답이 JSON이 아니면 OpenRouter에게는 성공이라 넘어가지 않는다. 목록의 다음 모델로 한 번 더 부르고, 두 번 모두
     * 청구되므로 사용량을 합친다.
     */
    @Test
    void asksTheNextModelWhenTheAnswerIsNotJson() {
        OpenAiCompatibleClient client = clientWith(List.of(GEMINI, MINI));
        expectPayload()
                .andExpect(jsonPath("$.models[0]").value(GEMINI))
                .andRespond(
                        withSuccess(answered(GEMINI, "{\"items\":[}", 900, 40, "0.0001"), MediaType.APPLICATION_JSON));
        expectPayload()
                .andExpect(jsonPath("$.model").value(MINI))
                .andRespond(
                        withSuccess(answered(MINI, "{\"items\":[]}", 900, 20, "0.0004"), MediaType.APPLICATION_JSON));

        AiResponse response = client.generate(new AiRequest("system", "내일 3시 미팅", List.of()));

        server.verify();
        assertThat(response.content()).isEqualTo("{\"items\":[]}");
        assertThat(response.model()).isEqualTo(MINI);
        assertThat(response.usage().inputTokens()).isEqualTo(1800);
        assertThat(response.usage().outputTokens()).isEqualTo(60);
        assertThat(response.usage().costUsd()).as("두 번 모두 청구된다").isEqualByComparingTo("0.0005");
    }

    /** 코드펜스로 감싼 JSON은 읽는 쪽이 벗긴다. 다시 부르지 않는다. */
    @Test
    void doesNotAskAgainForFencedJson() {
        OpenAiCompatibleClient client = clientWith(List.of(GEMINI, MINI));
        expectPayload()
                .andRespond(withSuccess(
                        answered(GEMINI, "```json\n{}\n```", 900, 10, "0.0001"), MediaType.APPLICATION_JSON));

        assertThat(client.generate(new AiRequest("system", "내일 3시 미팅", List.of()))
                        .model())
                .isEqualTo(GEMINI);
        server.verify();
    }

    /** 남은 모델이 없으면 받은 대로 돌려준다. 못 읽는 것은 읽는 쪽이 빈손으로 다룬다. */
    @Test
    void returnsAnUnreadableAnswerWhenNoModelIsLeft() {
        OpenAiCompatibleClient client = clientWith(List.of(MINI));
        expectPayload().andRespond(withSuccess(completion("이건 JSON이 아니다"), MediaType.APPLICATION_JSON));

        assertThat(client.generate(new AiRequest("system", "내일 3시 미팅", List.of()))
                        .content())
                .isEqualTo("이건 JSON이 아니다");
        server.verify();
    }

    private OpenAiCompatibleClient clientWith(List<String> models) {
        return new OpenAiCompatibleClient(builder, provider(null), "Provider", task -> models);
    }

    private static String answered(String model, String content, int input, int output, String cost) {
        return """
                {"model":"%s","choices":[{"message":{"content":%s}}],
                 "usage":{"prompt_tokens":%d,"completion_tokens":%d,"cost":%s}}
                """
                .formatted(model, new TextNode(content), input, output, cost);
    }

    private ResponseActions expectPayload() {
        return server.expect(requestTo(COMPLETIONS_URL));
    }

    private OpenAiCompatibleClient client(String imageDetail) {
        return new OpenAiCompatibleClient(builder, provider(imageDetail), "Provider");
    }

    private static AiProperties.Provider provider(String imageDetail) {
        return new AiProperties.Provider(BASE_URL, "key-1", MINI, true, null, imageDetail, null, null);
    }

    /** 모델의 답은 JSON 안에 문자열로 들어 있다. 그 이스케이프는 Jackson에게 맡긴다. */
    private static String completion(String content) {
        return """
                {"choices":[{"message":{"content":%s}}]}
                """
                .formatted(new TextNode(content));
    }
}
