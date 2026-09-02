package com.jaeychoi.omnime.domain.user.account;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;

/**
 * 회원 탈퇴. 계정과 그 계정이 로그인에 쓰던 모든 세션을 함께 지운다.
 *
 * <p><b>행을 지우지 않고 표시만 남긴다.</b> 지우면 그 사용자가 남긴 기록이 CASCADE로 열네 개 표에서
 * 함께 사라진다 — 탈퇴한 사람의 행동 기록을 남기기로 했으므로 그 방식은 쓸 수 없다.
 *
 * <p><b>DB를 먼저 하고 세션 폐기는 커밋된 뒤에 한다.</b> 둘은 함께 롤백되지 않는다. Redis를 먼저
 * 하면 뒤이은 DB 작업이 실패해도 폐기는 이미 벌어진 뒤이고 되돌릴 수 없다. 반대 방향 —— 커밋은 됐는데
 * 폐기가 실패하는 경우 —— 는 남지만, 그때는 저장된 탈퇴 표시가 막는다. <b>정확성은 폐기가 아니라 그
 * 표시에 걸려 있다.</b>
 */
@RequiredArgsConstructor
public class WithdrawUser {

    private final UserRepository users;
    private final RefreshTokenStore refreshTokens;
    private final AfterCommit afterCommit;
    private final Clock clock;

    public void withdraw(UUID userId) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));

        users.softDeleteById(userId, clock.instant());
        // 폐기가 실패해도 탈퇴 표시가 남아 인증 경로가 막는다. 반대로 먼저 폐기해 두면, DB가
        // 실패했을 때 멀쩡한 사용자의 세션만 끊긴 채로 끝난다.
        afterCommit.run(() -> refreshTokens.revokeAllForUser(userId));
    }
}
