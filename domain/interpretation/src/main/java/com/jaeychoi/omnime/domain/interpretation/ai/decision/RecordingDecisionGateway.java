package com.jaeychoi.omnime.domain.interpretation.ai.decision;

import java.time.Clock;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageEntry;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageLedger;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 부를 때마다 사용량을 장부에 남긴다. 해석 모델의 장부({@code RecordingAiGateway})와 같은 규칙이다 — 장부가 실패해도 답은 돌려준다. */
@Slf4j
@RequiredArgsConstructor
public class RecordingDecisionGateway implements DecisionGateway {

    private final DecisionGateway delegate;
    private final AiUsageLedger ledger;
    private final Clock clock;

    @Override
    public Decision decide(DecisionRequest request) {
        Decision decision = delegate.decide(request);
        request.caller().ifPresent(caller -> record(caller, decision));
        return decision;
    }

    private void record(AiCaller caller, Decision decision) {
        try {
            ledger.record(new AiUsageEntry(caller, decision.model(), decision.usage(), clock.instant()));
        } catch (RuntimeException failed) {
            log.warn("decision usage was not recorded for prompt {}: {}", caller.prompt(), failed.toString());
        }
    }
}
