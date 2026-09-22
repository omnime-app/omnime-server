package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;

/**
 * 나눠 달라고 한 결과. 담는 것이 하나뿐이라 타입도 얇다.
 *
 * <p><b>빈 목록이 오류가 아니다.</b> 나눌 것이 없는 글 — 한 가지 일만 적혀 있거나 아무것도 아닌 글 —
 * 이 실제로 있고, 그때 모델이 억지로 쪼개는 것보다 비워 돌려주는 편이 낫다. 그 뒤에 사용자에게 할
 * 말은 제안이 아니라 "나눌 것이 없었어요"다.
 */
public record InterpretedSteps(List<String> steps) {

    public InterpretedSteps {
        steps = steps == null ? List.of() : List.copyOf(steps);
    }
}
