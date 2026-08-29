package com.jaeychoi.omnime.domain.integration;

import java.time.Duration;
import java.time.Instant;

/**
 * 토큰 엔드포인트가 돌려준 것.
 *
 * <p>수명을 상수로 박지 않는다. 제공자 문서가 "일반적으로 14일/90일"이라고 말하면서도 응답값을 쓰라고
 * 하고 있으므로, 만료 시각은 언제나 이 응답에서 계산한다.
 *
 * <p>{@code refreshToken}은 갱신 응답에서 비어 있을 수 있다.
 * 둘 다 없음은 {@code null}이 아니라 비어 있는 값으로 다루지 않고 호출자가 명시적으로 판단한다.
 */
public record IntegrationTokens(
        String accessToken, String refreshToken, Duration expiresIn, Duration refreshTokenExpiresIn) {

    public boolean hasRefreshToken() {
        return refreshToken != null && !refreshToken.isBlank();
    }

    public Instant accessTokenExpiresAt(Instant now) {
        return now.plus(expiresIn);
    }

    /**
     * 제공자가 리프레시 토큰 수명을 주지 않으면 비어 있다. 문서에 적힌 90일을 대신 넣지 않는다 —
     * 지어낸 만료 시각은 멀쩡한 연동을 재동의 상태로 떨어뜨린다.
     */
    public Instant refreshTokenExpiresAt(Instant now) {
        return refreshTokenExpiresIn == null ? null : now.plus(refreshTokenExpiresIn);
    }
}
