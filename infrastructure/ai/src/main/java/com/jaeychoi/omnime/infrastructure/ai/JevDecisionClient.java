package com.jaeychoi.omnime.infrastructure.ai;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionQuestion;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;

/**
 * OpenRouter의 Jev 창구({@code POST /systemone}, TypeSafe System One 모양). 채팅 API가 아니다 — 본문은 상태 글 하나와 질문 표이고,
 * 답은 질문 열쇠마다 고른 보기·확률이다(OpenRouter 문서 "Jev", TypeSafe API 문서).
 *
 * <ul>
 *   <li>보기 고르기 → {@code {"type":"choice","instructions":…,"criteria":{보기: 설명|null}}}, 답 {@code choice · confidence}
 *   <li>예/아니오 → {@code {"type":"noul","instructions":…}}, 답 {@code noul}(예일 확률)
 * </ul>
 *
 * <p>출력은 무료라 사용량의 비용은 입력 몫이다 — 응답의 {@code usage.cost}를 그대로 장부에 쓴다.
 */
final class JevDecisionClient implements DecisionGateway {

    private final RestClient client;
    private final String apiKey;
    private final String model;

    JevDecisionClient(RestClient.Builder builder, AiProperties.Provider openrouter, AiProperties.Decisions decisions) {
        this.client = builder.baseUrl(openrouter.baseUrl()).build();
        this.apiKey = openrouter.apiKey();
        this.model = decisions.modelOrDefault();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Decision decide(DecisionRequest request) {
        Map<String, Object> response = client.post()
                .uri("/systemone")
                .header("Authorization", "Bearer " + apiKey)
                .body(payload(request))
                .retrieve()
                .body(Map.class);
        if (response == null || !(response.get("answers") instanceof Map<?, ?> rawAnswers)) {
            throw new IllegalStateException("decision response has no answers");
        }
        Map<String, Decision.Answer> answers = new LinkedHashMap<>();
        for (String key : request.questions().keySet()) {
            if (!(rawAnswers.get(key) instanceof Map<?, ?> raw)) {
                throw new IllegalStateException("decision response misses the answer " + key);
            }
            answers.put(key, answerOf((Map<String, Object>) raw));
        }
        Object answeredBy = response.get("model");
        return new Decision(answers, answeredBy instanceof String name ? name : model, usageOf(response));
    }

    private Map<String, Object> payload(DecisionRequest request) {
        Map<String, Object> questions = new LinkedHashMap<>();
        request.questions().forEach((key, question) -> questions.put(key, questionOf(question)));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("state", request.state());
        body.put("questions", questions);
        return body;
    }

    private static Map<String, Object> questionOf(DecisionQuestion question) {
        Map<String, Object> body = new LinkedHashMap<>();
        switch (question) {
            case DecisionQuestion.Choice choice -> {
                body.put("type", "choice");
                body.put("instructions", choice.instructions());
                body.put("criteria", new LinkedHashMap<>(choice.options()));
            }
            case DecisionQuestion.YesNo yesNo -> {
                body.put("type", "noul");
                body.put("instructions", yesNo.instructions());
            }
        }
        return body;
    }

    private static Decision.Answer answerOf(Map<String, Object> raw) {
        if ("noul".equals(raw.get("type"))) {
            double yes = doubleOf(raw.get("noul"));
            return new Decision.Answer(null, Math.max(yes, 1 - yes), yes);
        }
        Object choice = raw.get("choice");
        if (!(choice instanceof String chosen)) {
            throw new IllegalStateException("decision answer has no choice");
        }
        return new Decision.Answer(chosen, doubleOf(raw.get("confidence")), null);
    }

    @SuppressWarnings("unchecked")
    private static AiUsage usageOf(Map<String, Object> response) {
        if (!(response.get("usage") instanceof Map<?, ?> raw)) {
            return AiUsage.unreported();
        }
        Map<String, Object> usage = (Map<String, Object>) raw;
        Object cost = usage.get("cost");
        return new AiUsage(
                intOf(usage.get("input_tokens")),
                intOf(usage.get("output_tokens")),
                0,
                0,
                cost instanceof Number,
                cost instanceof Number number ? new BigDecimal(number.toString()) : BigDecimal.ZERO);
    }

    private static double doubleOf(Object value) {
        if (!(value instanceof Number number)) {
            throw new IllegalStateException("decision answer has no probability");
        }
        return number.doubleValue();
    }

    private static int intOf(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }
}
