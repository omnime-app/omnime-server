package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;

/**
 * 수신 시점에 한 번에 나오는 것들 — 저장할 벡터와 그것을 뜬 모델, 그리고 애초에 남길지에 대한 판정.
 *
 * <p>벡터가 비어 있으면 판정하지 못한 것이고, 그때 {@link RelevanceVerdict}는 통과다.
 */
public record InboundScreening(List<Float> embedding, String model, RelevanceVerdict verdict) {

    public InboundScreening {
        embedding = embedding == null ? List.of() : List.copyOf(embedding);
    }

    static InboundScreening undecidable() {
        return new InboundScreening(List.of(), null, RelevanceVerdict.undecidable());
    }

    public boolean worthKeeping() {
        return verdict.worthKeeping();
    }
}
