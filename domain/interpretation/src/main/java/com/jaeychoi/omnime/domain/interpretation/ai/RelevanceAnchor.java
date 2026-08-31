package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.UUID;

/**
 * 판정의 기준점 하나. 값은 코드가 아니라 테이블에 있다 — 어떤 문장이 기준으로 좋은지는 실제 대화를
 * 보고서야 알 수 있고, 그때마다 배포를 다시 하면 튜닝을 못 한다.
 *
 * <p>{@code embedding}이 비어 있으면 아직 벡터를 뜨지 않은 것이다. 마이그레이션은 외부 호출을 할 수
 * 없어 문장만 넣고, 서버가 이 상태를 보면 그때 채운다.
 */
public record RelevanceAnchor(UUID id, RelevanceAnchorKind kind, String text, List<Float> embedding, String model) {

    public RelevanceAnchor {
        embedding = embedding == null ? List.of() : List.copyOf(embedding);
    }

    /** 지금 모델로 뜬 벡터를 갖고 있는가. 모델이 바뀌었으면 다시 떠야 한다. */
    public boolean isEmbeddedWith(String currentModel) {
        return !embedding.isEmpty() && currentModel.equals(model);
    }
}
