package com.jaeychoi.omnime.domain.integration.message;

import java.util.List;
import java.util.UUID;

/**
 * 판정을 기다리는 메시지 하나. 판정에 필요한 것과 통과했을 때 해석으로 넘길 것이 함께 들어 있다 —
 * 워커가 통과 뒤에 연동을 다시 읽지 않아도 되도록.
 */
public record ScreeningCandidate(UUID messageId, UUID userId, String providerKey, String text, List<Float> embedding) {

    public ScreeningCandidate {
        embedding = embedding == null ? List.of() : List.copyOf(embedding);
    }
}
