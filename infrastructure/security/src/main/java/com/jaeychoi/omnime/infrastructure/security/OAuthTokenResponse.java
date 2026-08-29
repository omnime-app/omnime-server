package com.jaeychoi.omnime.infrastructure.security;

import java.time.Duration;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jaeychoi.omnime.domain.integration.IntegrationTokens;

/**
 * 토큰 엔드포인트의 응답. 제공자 DTO는 이 모듈 밖으로 나가지 않는다.
 *
 * <p>{@code refreshTokenExpiresIn}은 Webex가 주는 비표준 필드다. 없으면 없는 대로 둔다 — 문서에 적힌
 * "보통 90일"을 코드에 박으면 제공자가 정책을 바꾸는 날 조용히 틀린 만료 시각을 쓰게 된다.
 */
record OAuthTokenResponse(
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("refresh_token") String refreshToken,
        @JsonProperty("expires_in") Long expiresIn,
        @JsonProperty("refresh_token_expires_in") Long refreshTokenExpiresIn) {

    IntegrationTokens toTokens() {
        return new IntegrationTokens(
                accessToken,
                refreshToken,
                Duration.ofSeconds(expiresIn),
                refreshTokenExpiresIn == null ? null : Duration.ofSeconds(refreshTokenExpiresIn));
    }

    boolean isUsable() {
        return accessToken != null && !accessToken.isBlank() && expiresIn != null;
    }
}
