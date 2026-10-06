package com.jaeychoi.omnime.domain.integration.authorization;

import java.time.Instant;
import java.util.UUID;

/**
 * 사용자를 제공자 동의 화면으로 보내면서 서버가 붙잡아 두는 것.
 *
 * <p>{@code state}는 콜백이 우리가 시작한 흐름인지, 그리고 이 사용자의 것인지 확인하는 값이다. 한 번
 * 쓰면 지워지므로 같은 콜백을 두 번 보내도 두 번째는 통과하지 못한다.
 *
 * <p>{@code teamId}는 이 연동을 붙일 모임이다. 콜백에는 로그인 토큰도 경로의 모임도 없으므로 시작할 때 함께 적어 둔다 — 제공자
 * 콘솔의 Redirect URI를 모임마다 바꿀 수 없다.
 */
public record AuthorizationRequest(String state, UUID userId, UUID teamId, String providerKey, Instant expiresAt) {

    public boolean isExpiredAt(Instant now) {
        return !expiresAt.isAfter(now);
    }
}
