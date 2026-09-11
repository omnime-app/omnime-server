package com.jaeychoi.omnime.domain.user.auth.usecase;

import com.jaeychoi.omnime.domain.user.account.UserRepository;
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
 *
 * <p><b>재사용과 경합은 다르다.</b> 판정 기준은 <b>내가 토큰을 읽은 시점에 그것이 이미 쓰여 있었는가</b>다.
 *
 * <ul>
 *   <li>읽을 때 이미 쓰여 있었다 — 앞선 회전이 끝난 뒤에 같은 토큰이 다시 온 것이다. 재사용으로 보고
 *       계열을 폐기한다.
 *   <li>읽을 때는 살아 있었는데 표시에서 졌다 — 같은 토큰을 든 요청 둘이 겹친 것이다. 앱이 화면
 *       둘에서 동시에 401을 받으면 일상적으로 벌어진다.
 * </ul>
 *
 * <p>둘을 구분하지 않고 폐기하면, <b>경합에서 이긴 요청이 방금 받아 간 토큰을 진 요청이 지운다.</b>
 * 클라이언트는 200과 함께 받은 토큰을 저장해 두고 다음 갱신에서 영문 없이 로그아웃된다 —— 보안
 * 구멍은 아니지만(잘못되면 막히는 쪽으로 실패한다) 무작위 강제 로그아웃이다.
 *
 * <p>구분해도 재사용 감지는 그대로다. 탈취한 토큰을 나중에 쓰는 것은 회전이 끝난 뒤라 읽는 순간
 * 이미 쓰여 있고, 그 경로는 예전과 똑같이 계열을 죽인다.
 *
 * <p><b>탈퇴한 계정의 토큰은 새로 발급하지 않는다.</b> 탈퇴는 세션 폐기를 커밋 뒤에 하므로, 그 폐기가
 * 실패하면 이 경로가 탈퇴한 사람에게 토큰을 계속 내준다. 여기서 한 번 더 막고 남은 세션을 모두 폐기한다.
 */
@RequiredArgsConstructor
public class RefreshAccessToken {

    private final RefreshTokenStore refreshTokens;
    private final TokenPairIssuer tokenPairs;
    private final UserRepository users;

    public IssuedTokens refresh(String refreshTokenValue) {
        RefreshTokenRecord stored = refreshTokens
                .find(refreshTokenValue)
                .orElseThrow(() -> new InvalidRefreshTokenException("Unknown refresh token"));

        if (stored.used()) {
            refreshTokens.revokeFamily(stored.userId(), stored.familyId());
            throw new RefreshTokenReusedException();
        }

        if (users.findById(stored.userId()).isEmpty()) {
            refreshTokens.revokeAllForUser(stored.userId());
            throw new InvalidRefreshTokenException("The account behind this refresh token is not active");
        }

        // markUsed가 원자적이므로 겹친 요청 중 한 쪽만 통과한다. 진 쪽은 계열을 건드리지 않는다 —
        // 이긴 요청이 이 사이에 받아 간 새 토큰이 그 계열에 들어 있다.
        if (!refreshTokens.markUsed(refreshTokenValue)) {
            throw new InvalidRefreshTokenException("Refresh token was rotated by a concurrent request");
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
