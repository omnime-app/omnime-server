package com.jaeychoi.omnime.domain.user.account;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalFeedback;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 회원 탈퇴. 계정과 그 계정이 로그인에 쓰던 모든 세션을 함께 지운다.
 *
 * <p><b>행을 지우지 않고 표시만 남긴다.</b> 지우면 그 사용자가 남긴 기록이 CASCADE로 열네 개 표에서
 * 함께 사라진다 — 탈퇴한 사람의 행동 기록을 남기기로 했으므로 그 방식은 쓸 수 없다.
 *
 * <p><b>기록을 남기는 것과 장치를 남기는 것은 다르다.</b> 표시만 남기던 동안 기기 토큰·연동
 * 자격증명·웹훅 비밀값·서명 키가 전부 살아남았고, 그래서 탈퇴한 사람에게 푸시가 나가고 그 계정의
 * OAuth 토큰이 계속 제공자와 갱신됐다. 그 장치들을 놓는 일은 {@link WithdrawalTeardown} 구현들이
 * 관심사마다 하나씩 맡는다.
 *
 * <p><b>DB를 먼저 하고 세션 폐기는 커밋된 뒤에 한다.</b> 둘은 함께 롤백되지 않는다. Redis를 먼저
 * 하면 뒤이은 DB 작업이 실패해도 폐기는 이미 벌어진 뒤이고 되돌릴 수 없다. 반대 방향 —— 커밋은 됐는데
 * 폐기가 실패하는 경우 —— 는 남지만, 그때는 저장된 탈퇴 표시가 막는다. <b>정확성은 폐기가 아니라 그
 * 표시에 걸려 있다.</b>
 *
 * <p><b>같은 이유로 정리도 표시 뒤에 온다.</b> 정리를 먼저 하면 뒤이은 표시가 실패했을 때 멀쩡한
 * 사용자의 기기 토큰과 연동만 사라진다. 순서를 이렇게 두면 남는 실패는 "표시는 됐는데 장치가 덜
 * 치워진" 쪽인데, 그때도 발송과 등록은 표시를 보는 확인이 막는다.
 *
 * <p><b>한 관심사의 정리 실패가 나머지를 막지 않는다.</b> 여기서 예외를 올리면 호출자는 탈퇴가
 * 실패했다고 읽지만 표시는 이미 커밋된 뒤라 다시 부를 수도 없다 —— 두 번째 호출은 사용자를 찾지 못해
 * {@link UserNotFoundException}이다. 그래서 실패는 남기고 넘어가되, 무엇이 남았는지 로그에 적는다.
 *
 * <p><b>막는 일은 표시 전에 한다.</b> {@link WithdrawalBlocker} 중 하나라도 막으면 표시도 정리도 세션 폐기도 하지 않고
 * {@link WithdrawalBlockedException}으로 끝난다 — 모임에 남아 있는 사람은 나가거나 넘긴 뒤에 탈퇴한다.
 *
 * <p><b>사유는 표시와 한 트랜잭션에 남긴다.</b> 막혀서 탈퇴하지 못했으면 사유도 남지 않고, 사유만 남고 탈퇴는 안 된 줄이 생기지
 * 않는다. 사유 없는 탈퇴(1.11.0 앱은 본문 없이 부른다)는 전과 같고 줄을 만들지 않는다.
 */
@Slf4j
@RequiredArgsConstructor
public class WithdrawUser {

    private final UserRepository users;
    private final RefreshTokenStore refreshTokens;
    private final List<WithdrawalBlocker> blockers;
    private final List<WithdrawalTeardown> teardowns;
    private final AfterCommit afterCommit;
    private final Clock clock;

    /** @throws WithdrawalBlockedException 아직 탈퇴를 막는 소속이 있다(409) */
    public void withdraw(UUID userId) {
        withdraw(userId, null);
    }

    /**
     * @param feedback 탈퇴 사유. 앱이 보내지 않았으면 {@code null}이고 사유 줄을 남기지 않는다
     * @throws WithdrawalBlockedException 아직 탈퇴를 막는 소속이 있다(409). 사유도 남지 않는다
     */
    public void withdraw(UUID userId, WithdrawalFeedback feedback) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        List<WithdrawalBlock> blocks = blockers.stream()
                .flatMap(blocker -> blocker.blocksOf(userId).stream())
                .toList();
        if (!blocks.isEmpty()) {
            throw new WithdrawalBlockedException(userId, blocks);
        }

        if (feedback == null) {
            users.softDeleteById(userId, clock.instant());
        } else {
            users.softDeleteById(userId, clock.instant(), feedback);
        }
        teardowns.forEach(teardown -> tearDown(teardown, userId));
        // 폐기가 실패해도 탈퇴 표시가 남아 인증 경로가 막는다. 반대로 먼저 폐기해 두면, DB가
        // 실패했을 때 멀쩡한 사용자의 세션만 끊긴 채로 끝난다.
        afterCommit.run(() -> refreshTokens.revokeAllForUser(userId));
    }

    /**
     * {@code RuntimeException}만 잡으면 {@code Error} 하나에 나머지 관심사가 통째로 남는다. 힙이나
     * 스택이 무너진 상태에서 더 도는 것은 의미가 없으므로 {@link VirtualMachineError}만 그대로 올린다.
     */
    private void tearDown(WithdrawalTeardown teardown, UUID userId) {
        try {
            teardown.tearDown(userId);
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            log.warn(
                    "withdrawal teardown left residue: userId={} teardown={} reason={}",
                    userId,
                    teardown.getClass().getSimpleName(),
                    failure.toString());
        }
    }
}
