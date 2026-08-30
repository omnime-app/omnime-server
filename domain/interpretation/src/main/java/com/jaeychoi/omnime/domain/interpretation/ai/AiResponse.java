package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 모델이 돌려준 것. 본문만이 아니라 <b>어느 모델이 답했는지</b>도 함께 싣는다.
 *
 * <p>본문만 돌려주던 때는 잘못 읽힌 해석을 나중에 열어 봐도 어느 모델의 답인지 알 수 없었다. 설정에
 * 적힌 이름으로 대신할 수도 없다 — 주 제공자가 죽으면 폴백이 다른 모델로 답하고, OpenRouter는 같은
 * 별칭 뒤에서 실제 모델을 바꾼다. 그래서 응답이 말한 이름을 쓴다.
 */
public record AiResponse(String content, String model) {}
