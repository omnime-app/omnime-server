package com.jaeychoi.omnime.domain.user;

import java.util.UUID;

/** 액세스 토큰과 리프레시 토큰을 한 쌍으로 발급한다. 로그인·가입·재발급이 같은 경로를 쓴다. */
public class TokenPairIssuer {

    private final TokenIssuer tokenIssuer;
    private final RefreshTokenStore refreshTokens;

    public TokenPairIssuer(TokenIssuer tokenIssuer, RefreshTokenStore refreshTokens) {
        this.tokenIssuer = tokenIssuer;
        this.refreshTokens = refreshTokens;
    }

    /** 새 로그인. 새 계열을 시작한다. */
    public IssuedTokens issueNewSession(UUID userId) {
        return issue(userId, UUID.randomUUID());
    }

    /** 회전. 기존 계열을 유지해야 재사용 감지가 세션 단위로 동작한다. */
    public IssuedTokens issue(UUID userId, UUID familyId) {
        return new IssuedTokens(tokenIssuer.issueAccessToken(userId), refreshTokens.issue(userId, familyId));
    }
}
