package com.jaeychoi.omnime.domain.integration.message;

import java.util.List;

/**
 * 수신 시점에 판정기가 돌려주는 것. 벡터와 "남길 값어치가 있는가"다.
 *
 * <p>판정의 규칙은 {@code domain:interpretation}에 있고 이 모듈은 그것을 알지 못한다. 같은 모양의 값을
 * 두 도메인이 각자 들고 있고 그 사이의 변환만 {@code app:api}에 있다.
 */
public record InboundMessageScreening(List<Float> embedding, String model, boolean worthKeeping) {

    public InboundMessageScreening {
        embedding = embedding == null ? List.of() : List.copyOf(embedding);
    }

    /** 판정하지 못했을 때. 남긴다 — 판정기가 흔들렸다고 사용자의 메시지를 버리지 않는다. */
    public static InboundMessageScreening undecidable() {
        return new InboundMessageScreening(List.of(), null, true);
    }
}
