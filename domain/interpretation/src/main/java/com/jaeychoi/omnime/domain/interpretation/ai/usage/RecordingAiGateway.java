package com.jaeychoi.omnime.domain.interpretation.ai.usage;

import java.time.Clock;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 모델이 답할 때마다 사용량을 장부에 남긴다.
 *
 * <p><b>캐시 안쪽에 둔다.</b> 캐시에서 꺼낸 답은 모델을 부르지 않았으므로 돈이 들지 않았다 — 캐시
 * 바깥에 두면 부르지 않은 호출이 장부에 쌓여 예산을 깎는다.
 *
 * <p><b>누구 몫인지 모르는 호출은 남기지 않는다.</b> 예산은 사람마다 세는데, 주인이 없는 줄은 어느
 * 예산에도 넣을 수 없다. 운영 코드의 호출은 모두 {@link AiCaller}를 싣는다.
 *
 * <p><b>장부가 실패해도 답은 돌려준다.</b> 사용자가 기다린 해석을 기록 한 줄 때문에 버리면, 돈은 이미
 * 나갔는데 결과도 없다. 대신 시끄럽게 남긴다 — 기록이 빠지면 예산이 그만큼 느슨해진다.
 */
@Slf4j
@RequiredArgsConstructor
public class RecordingAiGateway implements AiGateway {

    private final AiGateway delegate;
    private final AiUsageLedger ledger;
    private final Clock clock;

    @Override
    public AiResponse generate(AiRequest request) {
        AiResponse response = delegate.generate(request);
        request.caller().ifPresent(caller -> record(caller, response));
        return response;
    }

    private void record(AiCaller caller, AiResponse response) {
        try {
            ledger.record(new AiUsageEntry(caller, response.model(), response.usage(), clock.instant()));
        } catch (RuntimeException notRecorded) {
            log.error("AI usage was not recorded for prompt {}", caller.prompt(), notRecorded);
        }
    }
}
