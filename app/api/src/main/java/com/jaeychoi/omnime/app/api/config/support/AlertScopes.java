package com.jaeychoi.omnime.app.api.config.support;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.jaeychoi.omnime.domain.support.ops.ButtonIds;

/** 에러 알림 조사 실행 한 번의 범위. 열쇠는 서버가 만든 대화 id — 도구는 이것으로만 범위를 찾는다. */
public final class AlertScopes {

    private final Map<UUID, ButtonIds.AlertButton> scopes = new ConcurrentHashMap<>();

    void open(UUID conversationId, ButtonIds.AlertButton alert) {
        scopes.put(conversationId, alert);
    }

    Optional<ButtonIds.AlertButton> of(UUID conversationId) {
        return Optional.ofNullable(scopes.get(conversationId));
    }

    void close(UUID conversationId) {
        scopes.remove(conversationId);
    }
}
