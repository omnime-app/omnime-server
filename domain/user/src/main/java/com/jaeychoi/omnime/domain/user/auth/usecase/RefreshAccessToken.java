package com.jaeychoi.omnime.domain.user.auth.usecase;

import com.jaeychoi.omnime.domain.user.auth.exception.InvalidRefreshTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.RefreshTokenReusedException;
import com.jaeychoi.omnime.domain.user.auth.model.IssuedTokens;
import com.jaeychoi.omnime.domain.user.auth.model.RefreshTokenRecord;
import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;

import lombok.RequiredArgsConstructor;

/**
 * 리프레시 토큰을 회전시키며 새 토큰 쌍을 발급한다.
 *
 * <p>회전만 하고 재사용 감지를 하지 않으면 회전의 보안 이득이 절반만 남는다. 이미 사용된 토큰이
 * 다시 오면 탈취로 보고 그 세션 계열을 통째로 폐기한다.
 */
@RequiredArgsConstructor
public class RefreshAccessToken {

    private final RefreshTokenStore refreshTokens;
    private final TokenPairIssuer tokenPairs;

    public IssuedTokens refresh(String refreshTokenValue) {
        RefreshTokenRecord stored = refreshTokens
                .find(refreshTokenValue)
                .orElseThrow(() -> new InvalidRefreshTokenException("Unknown refresh token"));

        // markUsed가 원자적이므로 동시 요청 중 한 쪽만 통과한다. 나머지는 재사용으로 처리된다.
        if (!refreshTokens.markUsed(refreshTokenValue)) {
            refreshTokens.revokeFamily(stored.userId(), stored.familyId());
            throw new RefreshTokenReusedException();
        }

        return tokenPairs.issue(stored.userId(), stored.familyId());
    }

    /** 로그아웃. 계열 전체를 폐기해 회전 사슬을 끊는다. */
    public void signOut(String refreshTokenValue) {
        refreshTokens
                .find(refreshTokenValue)
                .ifPresent(stored -> refreshTokens.revokeFamily(stored.userId(), stored.familyId()));
    }
}
