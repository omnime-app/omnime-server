package com.jaeychoi.omnime.app.api.config.support;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 제출 도구가 낸 분류 결과를 실행 한 번 동안 들고 있는다. 열쇠는 대화 id(= 건 id)이고 서버가 정한다 — 모델은 어느 건에 낼지 고를 수 없다.
 * 같은 실행에서 두 번 내면 처음 것을 둔다.
 */
public final class TriageInbox {

    private final Map<UUID, Object> results = new ConcurrentHashMap<>();

    void put(UUID caseId, Object result) {
        results.putIfAbsent(caseId, result);
    }

    <T> Optional<T> take(UUID caseId, Class<T> type) {
        Object result = results.remove(caseId);
        return type.isInstance(result) ? Optional.of(type.cast(result)) : Optional.empty();
    }

    void clear(UUID caseId) {
        results.remove(caseId);
    }
}
