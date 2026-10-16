package com.jaeychoi.omnime.domain.interpretation.ai.decision;

/**
 * 정해진 보기 중 하나를 고르거나 예/아니오를 답하는 모델. 지금 구현은 TypeSafe Jev(OpenRouter 경유)이고 바꿀 때는 어댑터와 설정의 모델 이름만 바뀐다. 글을 만들지 않는다 — 길을 고르고 가르는 데만
 * 쓴다. 질문 여럿을 한 번에 묻고, 답마다 확률이 붙는다.
 *
 * <p>값이 싸다(입력 100만 토큰당 $0.042, 출력 무료) — 2026-10-16 시험은 {@code study/2026-10-16/jev-bench/}.
 */
public interface DecisionGateway {

    /**
     * @throws RuntimeException 부르지 못했거나 답을 읽지 못했다. 부르는 쪽이 실패를 어떻게 다룰지 정한다
     */
    Decision decide(DecisionRequest request);
}
