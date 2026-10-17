package com.jaeychoi.omnime.domain.interpretation.ai.decision;

import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;

/**
 * 받은 답. 물은 열쇠마다 하나다.
 *
 * @param model 실제로 답한 모델(판 날짜까지, 예: {@code typesafe/jev-1.13-20260917})
 */
public record Decision(Map<String, Answer> answers, String model, AiUsage usage) {

    public Decision {
        answers = Map.copyOf(answers);
    }

    public Optional<Answer> answer(String key) {
        return Optional.ofNullable(answers.get(key));
    }

    /**
     * 한 질문의 답.
     *
     * @param choice 고른 보기(보기 고르기). 예/아니오면 {@code null}
     * @param confidence 확률이 한 보기에 얼마나 몰렸나(0~1). 예/아니오면 "예" 확률에서 센 값
     * @param yes "예"일 확률(예/아니오). 보기 고르기면 {@code null}
     */
    public record Answer(String choice, double confidence, Double yes) {}
}
