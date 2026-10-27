package com.jaeychoi.omnime.domain.assistant;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 에이전트 실행 한 번이 누구 몫인가.
 *
 * <p><b>서버가 이미 확인한 신원으로만 만든다</b> — 앱·분석·메신저는 작업 행의 userId, 바깥 MCP는 검증한 토큰.
 * 모델이 낸 글이나 도구 입력에서 만들지 않는다. 도구 입력 모양에 사용자 칸이 아예 없는 이유다.
 * 모든 도구 호출과 참조 풀기가 이 값으로 권한을 따진다.
 *
 * <p>{@code connectionId}는 메신저 길에서만 있다 — 어느 연동으로 받은 묶음인지.
 */
public record AgentPrincipal(UUID userId, AgentChannel channel, Optional<UUID> connectionId) {
    public AgentPrincipal {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(channel, "channel");
        connectionId = connectionId == null ? Optional.empty() : connectionId;
        if (channel == AgentChannel.MESSENGER && connectionId.isEmpty()) {
            throw new IllegalArgumentException("a messenger principal needs its connection");
        }
    }

    public static AgentPrincipal of(UUID userId, AgentChannel channel) {
        return new AgentPrincipal(userId, channel, Optional.empty());
    }

    public static AgentPrincipal messenger(UUID userId, UUID connectionId) {
        return new AgentPrincipal(userId, AgentChannel.MESSENGER, Optional.of(connectionId));
    }
}
