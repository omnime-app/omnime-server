package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;

/**
 * 이 해석 결과를 사용자 확인 없이 확정해도 되는지 판정한다.
 *
 * <p>판정 근거인 자동화 설정은 {@code domain:user}에 있고 {@code domain:interpretation}은 그 모듈을
 * 알지 못한다. 엮는 일은 {@code app:api}가 한다.
 *
 * <p>{@code type}을 함께 받는 이유는 자동화 설정이 <b>조치별로</b> 판정하기 때문이다 — 취소는 자동
 * 모드에서도 확인을 받고, 변경은 생성보다 높은 신뢰도 하한을 넘어야 자동으로 넘어간다. 이 인자가 없으면
 * 그 규칙이 동작할 수 없다.
 */
public interface ProposalReviewPolicy {

    /**
     * {@code connectionId}는 <b>어느 연동에서 왔는지</b>다. 사용자가 워크스페이스마다 다른 반영
     * 방식을 걸 수 있어서, 같은 제공자라도 어느 연동이냐에 따라 판정이 갈린다.
     *
     * <p>{@code null}이면 연동에서 온 입력이 아니거나 어느 연동인지 못 푼 것이다. 그때는 제공자 단위
     * 설정으로 떨어진다 — 판정을 막을 이유가 아니다.
     */
    ProposalReview review(
            UUID userId, InterpretationSource source, ProposalType type, double confidence, UUID connectionId);
}
