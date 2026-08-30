package com.jaeychoi.omnime.infrastructure.integration;

import java.time.Duration;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationInstallation;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;

/**
 * 토큰 엔드포인트의 응답. 제공자 DTO는 이 모듈 밖으로 나가지 않는다.
 *
 * <p>제공자 사이의 세 가지 차이를 여기서 흡수한다.
 *
 * <ul>
 *   <li>{@code ok} — Slack은 실패도 HTTP 200으로 답하고 이 필드에만 싣는다. 이 필드를 주지 않는
 *       제공자(Webex)는 상태 코드가 실패를 말하므로, 없음을 실패로 읽지 않는다.
 *   <li>{@code authed_user} — Slack은 사용자 토큰을 여기 중첩해 넣고 최상위 {@code access_token}에는 봇
 *       토큰을 담는다. 봇은 채널에 초대되기 전에는 아무것도 읽지 못하므로 있으면 사용자 쪽을 고른다.
 *       수명과 리프레시 토큰도 같은 자리에 있으므로 셋을 함께 가져온다.
 *   <li>{@code expires_in} — Slack은 token rotation을 켜지 않는 한 주지 않는다. 없음은 오류가 아니라
 *       "만료가 없다"는 뜻이다.
 * </ul>
 *
 * <p>{@code refreshTokenExpiresIn}은 Webex가 주는 비표준 필드다. 없으면 없는 대로 둔다 — 문서에 적힌
 * "보통 90일"을 코드에 박으면 제공자가 정책을 바꾸는 날 조용히 틀린 만료 시각을 쓰게 된다.
 *
 * <p>{@code guild}는 Discord가 봇을 넣은 서버를 알려 주는 자리다. 문서는 {@code bot} 밖의 스코프를 함께
 * 요청하면 "a complete authorization code grant flow"로 이어진다고 말하고, 그 토큰 응답 예시에 사용자가
 * 선택기에서 고른 길드가 통째로 실려 있다. 이 사실을 어디서도 다시 물을 수 없다 —
 * {@code /users/@me/guilds}는 사용자가 속한 길드 전부를 주지 방금 무엇을 골랐는지는 말해 주지 않는다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record OAuthTokenResponse(
        Boolean ok,
        String error,
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("refresh_token") String refreshToken,
        @JsonProperty("expires_in") Long expiresIn,
        @JsonProperty("refresh_token_expires_in") Long refreshTokenExpiresIn,
        @JsonProperty("authed_user") AuthedUser authedUser,
        Guild guild) {

    /**
     * Discord가 봇을 넣은 서버. Guild 객체는 크지만 우리가 쓰는 것은 식별자와 이름 둘뿐이고, 나머지는
     * {@code @JsonIgnoreProperties}가 흘려 보낸다. 제공자 DTO는 이 모듈 밖으로 나가지 않으므로 도메인은
     * "길드"가 아니라 {@link IntegrationInstallation}만 본다.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Guild(String id, String name) {}

    /** Slack이 사용자 토큰을 담는 자리. 토큰 하나에 딸린 값이므로 수명과 리프레시 토큰도 여기 있다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AuthedUser(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("refresh_token") String refreshToken,
            @JsonProperty("expires_in") Long expiresIn) {

        boolean isUsable() {
            return accessToken != null && !accessToken.isBlank();
        }
    }

    /** {@code ok}를 주지 않는 제공자는 상태 코드로 실패를 말한다. 없음을 실패로 읽지 않는다. */
    boolean isFailure() {
        return Boolean.FALSE.equals(ok);
    }

    boolean isUsable() {
        String token = chosenAccessToken();
        return token != null && !token.isBlank();
    }

    IntegrationTokens toTokens() {
        boolean user = usesUserToken();
        return new IntegrationTokens(
                chosenAccessToken(),
                user ? authedUser.refreshToken() : refreshToken,
                seconds(user ? authedUser.expiresIn() : expiresIn),
                seconds(refreshTokenExpiresIn),
                installation());
    }

    /**
     * 설치 대상을 말해 주지 않는 제공자에게는 비어 있다. Slack의 {@code team}은 여기에 넣지 않는다 —
     * 워크스페이스는 계정 응답의 {@code team_id}가 이미 알려 주고, 사용자 토큰이 볼 수 있는 대화는
     * 워크스페이스가 아니라 사람마다 다르므로 계정 식별자에서 사용자를 떼면 안 된다.
     */
    private IntegrationInstallation installation() {
        return guild == null ? null : new IntegrationInstallation(guild.id(), guild.name());
    }

    private boolean usesUserToken() {
        return authedUser != null && authedUser.isUsable();
    }

    private String chosenAccessToken() {
        return usesUserToken() ? authedUser.accessToken() : accessToken;
    }

    /** 수명을 주지 않으면 만료가 없다는 뜻이다. 지어낸 값을 채우지 않는다. */
    private static Duration seconds(Long value) {
        return value == null ? null : Duration.ofSeconds(value);
    }
}
