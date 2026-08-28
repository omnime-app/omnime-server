package com.jaeychoi.omnime.domain.user;

import java.util.UUID;

/**
 * 회원 탈퇴. 계정과 그 계정이 로그인에 쓰던 모든 세션을 함께 지운다.
 *
 * <p>리프레시 토큰을 먼저 폐기하고 그다음 계정 데이터를 지운다. 순서를 반대로 하면, 데이터 삭제는
 * 성공했는데 토큰 폐기가 실패하는 경우 이미 사라진 사용자로 계속 액세스 토큰을 재발급받을 수 있다.
 * 반대로 폐기만 성공하고 삭제가 실패하면 사용자는 다시 로그인해야 하지만 데이터가 새는 일은 없다.
 */
public class WithdrawUser {

    private final UserRepository users;
    private final RefreshTokenStore refreshTokens;

    public WithdrawUser(UserRepository users, RefreshTokenStore refreshTokens) {
        this.users = users;
        this.refreshTokens = refreshTokens;
    }

    public void withdraw(UUID userId) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));

        refreshTokens.revokeAllForUser(userId);
        users.deleteById(userId);
    }
}
