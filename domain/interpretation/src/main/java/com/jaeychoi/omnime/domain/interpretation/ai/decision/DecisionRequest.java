package com.jaeychoi.omnime.domain.interpretation.ai.decision;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;

/**
 * 한 번 부를 것 — 판단할 글과 질문들. 질문은 서로를 보지 않고 따로 답한다.
 *
 * @param state 판단할 글. 질문의 열쇠(id)는 모델이 보지 않는다
 * @param questions 열쇠 → 질문. 답도 같은 열쇠로 온다
 * @param caller 누구 몫인지(사용량 장부). 없으면 장부에 남지 않는다
 */
public record DecisionRequest(String state, Map<String, DecisionQuestion> questions, Optional<AiCaller> caller) {

    public DecisionRequest {
        if (state == null || state.isBlank() || questions == null || questions.isEmpty()) {
            throw new IllegalArgumentException("a decision needs a state and at least one question");
        }
        questions = Collections.unmodifiableMap(new LinkedHashMap<>(questions));
        caller = caller == null ? Optional.empty() : caller;
    }
}
