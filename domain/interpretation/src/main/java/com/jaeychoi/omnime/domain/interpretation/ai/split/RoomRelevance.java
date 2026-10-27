package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionQuestion;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 메신저 방 묶음이 일정 얘기인가 — 판정 모델(Jev)에게 예·아니오 하나를 묻는다(질문 글 {@code decide/route-relevant}). 임베딩 관문과 방 묶음
 * 다음의 두 번째 거르기이고, 아니라고 확신하면 에이전트를 부르지 않는다. 출력이 없어 한 번에 약 0.045원이다.
 *
 * <p>시험 20묶음(2026-10-16): 잡담 0.29 이하, 일정 0.68 이상. 문턱({@code dropBelow})은 {@code interpretation.route.room-drop-below}다.
 * 부르지 못하면 잡담이라 하지 않는다 — 에이전트가 읽는다(틀린 "잡담"은 일정을 잃는다).
 */
@Slf4j
@RequiredArgsConstructor
public final class RoomRelevance {
    private final DecisionGateway decisions;
    private final PromptSource prompts;
    private final double dropBelow;

    public boolean isSmallTalk(UUID userId, String bundle) {
        try {
            var catalog = prompts.current();
            Decision decision = decisions.decide(new DecisionRequest(
                    bundle,
                    Map.of(
                            "relevant",
                            new DecisionQuestion.YesNo(
                                    catalog.text("route-relevant").strip())),
                    Optional.of(new AiCaller(userId, catalog.version("route-relevant"), true))));
            Double yes = decision.answer("relevant").orElseThrow().yes();
            return yes != null && yes < dropBelow;
        } catch (RuntimeException failed) {
            log.warn("room relevance decision skipped: {}", failed.toString());
            return false;
        }
    }
}
