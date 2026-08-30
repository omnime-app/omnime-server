package com.jaeychoi.omnime.domain.integration.connection;

import java.net.URI;

/**
 * 제공자의 OAuth 엔드포인트에 말을 거는 포트.
 *
 * <p>client secret은 이 포트 뒤에서만 존재한다. 앱은 authorize URL만 받고 토큰 교환은 서버가 한다 —
 * 앱에 secret을 두면 배포된 바이너리에서 뽑아낼 수 있다.
 */
public interface IntegrationOAuthGateway {

    URI authorizeUrl(String providerKey, String state);

    IntegrationTokens exchangeCode(String providerKey, String code);

    IntegrationTokens refresh(String providerKey, String refreshToken);

    /**
     * 제공자 쪽 토큰을 무효화한다. 제공자가 폐기 엔드포인트를 주지 않으면 아무 일도 하지 않는다.
     * 연동을 끊는 일이 여기서 실패해 막히면 안 되므로 실패해도 예외를 올리지 않는다.
     */
    void revoke(String providerKey, String accessToken);
}
