package com.jaeychoi.omnime.domain.interpretation.ai.usage;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * 한 사람이 한 달에 쓸 수 있는 AI 비용. <b>최악의 경우에도 AI 비용이 순매출의 13%를 넘지 않게</b> 묶는 값이다
 * (2026-09-28 결정 — Plus 6,900원에서 부가세·애플 수수료 15%를 뺀 5,332원의 13%, 693원).
 *
 * <p><b>사용자가 보낸 요청은 막지 않는다</b> — 횟수가 남아 있으면 언제나 쓸 수 있다는 것이 요금제의 약속이다
 * (2026-09-28 결정). 이 예산이 거르는 것은 사용자가 누르지 않은 호출, 메신저 자동 분석이다. 메신저는 횟수에 세지 않아
 * 비용이 끝없이 늘 수 있기 때문이다. 사용자가 쓴 비용도 합계에는 들어가므로, 사용자가 많이 쓴 달에는 메신저가 먼저 멈춘다.
 *
 * <p><b>판정은 예약으로 한다.</b> 이미 쓴 비용에 아직 돌지 않은 요청들의 최악 비용을 더하고, 새 요청의 최악 비용까지
 * 더해도 넘지 않을 때만 받는다 — 그래서 요청이 몇 개가 동시에 돌아도 한 달 합계가 이 값을 넘지 않는다.
 *
 * @param enforced 거짓이면 막지 않는다. 요금제를 모르는 자리(시험)에서 쓴다
 * @param limitUsd 한 달 한도(달러)
 * @param worstRequestUsd 요청 하나의 최악 비용. 글자·사진·출력 상한을 모두 채운 값으로, 예약에 쓴다
 * @param unreportedInputUsdPerToken 제공자가 비용을 알려 주지 않은 호출(OpenAI 직접)을 셀 때 쓰는 입력 토큰 값
 * @param unreportedOutputUsdPerToken 같은 경우의 출력 토큰 값
 */
public record AiCostBudget(
        boolean enforced,
        BigDecimal limitUsd,
        BigDecimal worstRequestUsd,
        BigDecimal unreportedInputUsdPerToken,
        BigDecimal unreportedOutputUsdPerToken) {

    public AiCostBudget {
        Objects.requireNonNull(limitUsd, "limitUsd");
        Objects.requireNonNull(worstRequestUsd, "worstRequestUsd");
        Objects.requireNonNull(unreportedInputUsdPerToken, "unreportedInputUsdPerToken");
        Objects.requireNonNull(unreportedOutputUsdPerToken, "unreportedOutputUsdPerToken");
    }

    /** 막지 않는 예산. */
    public static AiCostBudget unlimited() {
        return new AiCostBudget(false, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    /**
     * 이미 쓴 것과 예약된 것에 요청 하나를 더해도 한도 안인지.
     *
     * @param spentUsd 이번 구간에 이미 쓴 비용
     * @param pendingRequests 받아 두었지만 아직 모델을 부르지 않은 요청 수. 하나마다 최악 비용을 잡아 둔다
     */
    public boolean admits(BigDecimal spentUsd, long pendingRequests) {
        if (!enforced) {
            return true;
        }
        BigDecimal reserved = worstRequestUsd.multiply(BigDecimal.valueOf(pendingRequests + 1));
        return spentUsd.add(reserved).compareTo(limitUsd) <= 0;
    }
}
