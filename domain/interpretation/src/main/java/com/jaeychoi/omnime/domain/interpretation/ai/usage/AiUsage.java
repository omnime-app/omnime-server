package com.jaeychoi.omnime.domain.interpretation.ai.usage;

import java.math.BigDecimal;

/**
 * 한 번 부른 값. 제공자가 응답에 적어 준 토큰 수와 비용이다.
 *
 * <p><b>비용은 제공자가 알려 줄 때만 있다.</b> OpenRouter는 모든 응답에 {@code usage.cost}(달러 크레딧)를
 * 싣지만 OpenAI 직접 호출은 싣지 않는다. 알려 주지 않은 비용을 여기서 가격표로 채우지 않는다 — 가격표는
 * 바뀌고, 채운 값과 실제 청구가 어긋나면 어느 쪽이 맞는지 나중에 가릴 수 없다. 없으면 {@code costReported}가
 * 거짓이고 비용은 0이다. 예산처럼 비용이 꼭 필요한 쪽이 토큰 수로 다시 계산한다.
 *
 * @param cachedInputTokens 입력 가운데 제공자의 프롬프트 캐시에서 싸게 읽힌 토큰
 * @param reasoningTokens 출력 가운데 생각하는 모델이 답 밖에서 쓴 토큰
 */
public record AiUsage(
        int inputTokens,
        int outputTokens,
        int cachedInputTokens,
        int reasoningTokens,
        boolean costReported,
        BigDecimal costUsd) {

    public AiUsage {
        costUsd = costUsd == null ? BigDecimal.ZERO : costUsd;
    }

    /**
     * 두 번 부른 것을 합친 사용량. 첫 답을 못 읽어 다음 모델로 다시 불렀을 때 <b>둘 다 청구된다</b> — 하나만 남기면 장부가
     * 그만큼 싸게 적힌다. 비용은 둘 다 알려 줬을 때만 알려진 것으로 둔다.
     */
    public AiUsage plus(AiUsage other) {
        return new AiUsage(
                inputTokens + other.inputTokens,
                outputTokens + other.outputTokens,
                cachedInputTokens + other.cachedInputTokens,
                reasoningTokens + other.reasoningTokens,
                costReported && other.costReported,
                costUsd.add(other.costUsd));
    }

    /** 제공자가 사용량을 싣지 않은 응답. 예전에 캐시에 적힌 응답도 이것으로 읽힌다. */
    public static AiUsage unreported() {
        return new AiUsage(0, 0, 0, 0, false, BigDecimal.ZERO);
    }
}
