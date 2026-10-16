package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionQuestion;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionRequest;

/**
 * OpenRouter Jev 창구의 계약(문서 "Jev" · TypeSafe API): {@code POST /systemone}, 본문은 상태 글과 질문 표, 답은 질문 열쇠마다. 2026-10-16
 * 실제 호출로 확인한 응답 모양을 그대로 쓴다.
 */
class JevDecisionClientTest {

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final JevDecisionClient client = new JevDecisionClient(
            builder,
            new AiProperties.Provider("https://openrouter.ai/api/v1", "test-key", null, null, null, null, null, null),
            new AiProperties.Decisions(null, null, null));

    @Test
    void sendsTypedQuestionsAndReadsTheAnswers() {
        server.expect(requestTo("https://openrouter.ai/api/v1/systemone"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(jsonPath("$.model").value("typesafe/jev-1.13"))
                .andExpect(jsonPath("$.state").value("팀 주간 회의"))
                .andExpect(jsonPath("$.questions.category.type").value("choice"))
                .andExpect(jsonPath("$.questions.category.criteria.NONE").value("Nothing fits."))
                .andExpect(jsonPath("$.questions.relevant.type").value("noul"))
                .andRespond(withSuccess(
                        """
                        {"model":"typesafe/jev-1.13-20260917",
                         "answers":{"category":{"type":"choice","choice":"회의","confidence":0.97,
                                                "probabilities":{"회의":0.97,"약속":0.02,"NONE":0.01}},
                                    "relevant":{"type":"noul","noul":0.2}},
                         "usage":{"input_tokens":288,"output_tokens":20,"cost":1.2096e-05},
                         "provider":"TypeSafe"}
                        """,
                        MediaType.APPLICATION_JSON));
        Map<String, String> options = new LinkedHashMap<>();
        options.put("회의", null);
        options.put("약속", null);
        options.put("NONE", "Nothing fits.");
        Map<String, DecisionQuestion> questions = new LinkedHashMap<>();
        questions.put("category", new DecisionQuestion.Choice("Which category?", options));
        questions.put("relevant", new DecisionQuestion.YesNo("Is this about a plan?"));

        Decision decision = client.decide(new DecisionRequest("팀 주간 회의", questions, Optional.empty()));

        server.verify();
        assertThat(decision.model()).isEqualTo("typesafe/jev-1.13-20260917");
        assertThat(decision.answer("category").orElseThrow().choice()).isEqualTo("회의");
        assertThat(decision.answer("category").orElseThrow().confidence()).isEqualTo(0.97);
        assertThat(decision.answer("relevant").orElseThrow().yes()).isEqualTo(0.2);
        assertThat(decision.answer("relevant").orElseThrow().confidence()).isEqualTo(0.8);
        assertThat(decision.usage().inputTokens()).isEqualTo(288);
        assertThat(decision.usage().costReported()).isTrue();
        assertThat(decision.usage().costUsd()).isEqualByComparingTo(new BigDecimal("0.000012096"));
    }

    /** 물은 질문의 답이 빠지면 읽지 않는다 — 빈 답으로 길을 고르지 않게. */
    @Test
    void refusesAnAnswerMissingAQuestion() {
        server.expect(requestTo("https://openrouter.ai/api/v1/systemone"))
                .andRespond(withSuccess(
                        "{\"model\":\"typesafe/jev-1.13\",\"answers\":{},\"usage\":{}}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.decide(new DecisionRequest(
                        "x",
                        Map.of("relevant", new DecisionQuestion.YesNo("Is this about a plan?")),
                        Optional.empty())))
                .hasMessageContaining("misses the answer relevant");
    }
}
