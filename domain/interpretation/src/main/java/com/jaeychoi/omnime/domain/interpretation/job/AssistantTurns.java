package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.Optional;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationAnswer;

/**
 * 요청을 에이전트가 답한다. 에이전트가 맡지 않는 요청(아직 도구가 없는 사진·@모임·메신저·분석)이면 비어 있고, 그때는 해석 길이
 * 답한다. 어느 요청을 맡을지는 에이전트가 다룰 수 있는 것으로 정한다 — 옛 길을 켜고 끄는 스위치가 아니다.
 */
public interface AssistantTurns {
    Optional<InterpretationAnswer> answer(InterpretationJob job);

    AssistantTurns NONE = job -> Optional.empty();
}
