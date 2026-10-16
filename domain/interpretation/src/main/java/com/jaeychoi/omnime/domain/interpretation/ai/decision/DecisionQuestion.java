package com.jaeychoi.omnime.domain.interpretation.ai.decision;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 한 질문. 질문 글은 영어로 쓴다 — 모델이 영어에서 가장 정확하다(상태 글은 한국어여도 된다). */
public sealed interface DecisionQuestion {

    String instructions();

    /**
     * 보기 중 하나 고르기. 보기 설명이 비어 있으면 이름만으로 고른다. 모델은 앞 보기 쪽으로 기우는 버릇이 있다.
     *
     * @param options 보기 이름 → 설명(없으면 {@code null}), 넣은 차례 그대로
     */
    record Choice(String instructions, Map<String, String> options) implements DecisionQuestion {
        public Choice {
            if (options == null || options.isEmpty()) {
                throw new IllegalArgumentException("a choice needs options");
            }
            options = Collections.unmodifiableMap(new LinkedHashMap<>(options));
        }
    }

    /** 예/아니오. 답은 "예"일 확률이다. */
    record YesNo(String instructions) implements DecisionQuestion {}
}
