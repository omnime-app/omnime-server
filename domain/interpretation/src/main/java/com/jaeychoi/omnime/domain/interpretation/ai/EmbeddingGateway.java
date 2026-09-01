package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;

/**
 * 문장을 벡터로 옮기는 자리. 제공자는 {@code infrastructure:ai}에 있다.
 *
 * <p>차원은 모델이 정하고 저장 컬럼이 그 차원에 고정돼 있다. 모델을 바꾸면 좌표계가 통째로 달라져
 * 이전 벡터와 비교한 값은 뜻이 없으므로, 바꿀 때는 저장된 벡터를 함께 비워야 한다.
 */
public interface EmbeddingGateway {

    /** 어느 모델로 떴는지. 저장된 벡터가 지금 모델의 것인지 가리는 데 쓴다. */
    String model();

    /** 찾는 쪽으로 뜬다. 선별 관문처럼 양쪽이 같은 성질인 비교는 이것을 쓴다. */
    default List<Float> embed(String text) {
        return embedAll(List.of(text), EmbeddingRole.QUERY).getFirst();
    }

    /** 여러 문장을 한 번에. 기동 때 앵커를 채우는 경로가 이것을 쓴다. */
    default List<List<Float>> embedAll(List<String> texts) {
        return embedAll(texts, EmbeddingRole.QUERY);
    }

    /**
     * 역할을 정해 뜬다. 검색은 질의와 찾히는 쪽에 서로 다른 접두어를 붙여야 하고, 그 이유는
     * {@link EmbeddingRole}에 적어 뒀다.
     */
    List<List<Float>> embedAll(List<String> texts, EmbeddingRole role);
}
