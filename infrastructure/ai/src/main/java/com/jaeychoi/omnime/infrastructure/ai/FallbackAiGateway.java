package com.jaeychoi.omnime.infrastructure.ai;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class FallbackAiGateway implements AiGateway {

    private final AiGateway primary;
    private final AiGateway fallback;
    private final boolean fallbackEnabled;

    /**
     * 주 제공자가 <b>어떤 이유로든</b> 실패하면 보조로 넘긴다.
     *
     * <p>전에는 재시도할 만한 실패(연결 실패·5xx·429)만 넘겼는데, 그 분류에 들지 않는 실패가 곧
     * 해석 전체의 실패가 됐다. 실제로 OpenRouter가 크레딧 부족으로 402를 돌려주자 보조 제공자를
     * 놔둔 채 잡이 그대로 죽었다. 같은 요청을 처리할 수 있는 제공자가 남아 있는데 쓰지 않을 이유가 없다.
     *
     * <p>사유는 반드시 남긴다. 조용히 넘기면 주 제공자가 계속 죽어 있어도 아무도 모른다.
     */
    @Override
    public AiResponse generate(AiRequest request) {
        try {
            return primary.generate(request);
        } catch (RuntimeException primaryFailure) {
            if (!fallbackEnabled) throw primaryFailure;
            log.warn("Primary AI provider failed; falling back to secondary provider", primaryFailure);
            try {
                return fallback.generate(request);
            } catch (RuntimeException fallbackFailure) {
                // 둘 다 실패했다. 하나만 남기면 왜 폴백까지 갔는지 알 수 없다.
                fallbackFailure.addSuppressed(primaryFailure);
                throw fallbackFailure;
            }
        }
    }
}
