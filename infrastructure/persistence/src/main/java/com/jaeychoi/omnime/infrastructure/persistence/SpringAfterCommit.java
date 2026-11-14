package com.jaeychoi.omnime.infrastructure.persistence;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.extern.slf4j.Slf4j;

/**
 * 커밋 뒤로 미루는 일을 스프링 트랜잭션에 건다. <b>이 구현이 persistence에 있는 이유는 "커밋"이라는
 * 사건을 소유한 곳이 여기이기 때문이다</b> — 미루는 쪽(Redis)이 아니라 기준이 되는 쪽에 둔다.
 *
 * <p><b>미룬 일이 실패해도 위로 올리지 않는다.</b> 커밋은 이미 끝나서 되돌릴 것이 없고, 여기서
 * 예외를 던지면 성공한 요청이 실패로 보인다 — 탈퇴가 됐는데 앱에는 "실패했어요"가 뜨는 식이다.
 * 대신 남긴다. 정확성을 이 실행에 걸지 않는 이유는 {@link AfterCommit}에 적어 뒀다.
 *
 * <p><b>커밋 뒤 일 안에서 다시 미루면 곧바로 돈다.</b> 커밋 뒤 일이 도는 동안에도 스프링의 동기화는 아직 켜져 있어, 그 안에서 새로 건
 * 동기화는 등록만 되고 <b>불리지 않는다</b> — 이미 커밋이 끝나 다시 돌 차례가 없다. 커밋 뒤 일이 푸시를 보내면 푸시 입구가 제 보내기를
 * 다시 커밋 뒤로 미루는데, 그 보내기가 조용히 사라지던 자리다. 미룰 커밋이 이미 지나갔으니 곧바로 한다.
 */
@Slf4j
final class SpringAfterCommit implements AfterCommit {

    /** 이 스레드가 지금 커밋 뒤 일을 돌리는 중인가. */
    private static final ThreadLocal<Boolean> RUNNING_AFTER_COMMIT = ThreadLocal.withInitial(() -> false);

    @Override
    public void run(Runnable action) {
        if (RUNNING_AFTER_COMMIT.get()) {
            // 커밋은 이미 끝났다. 여기서 동기화를 새로 걸면 불리지 않는다.
            action.run();
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            // 미룰 커밋이 없다. 여기서 넘어가면 트랜잭션 없는 호출부에서 이 일이 통째로 사라진다.
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                RUNNING_AFTER_COMMIT.set(true);
                try {
                    action.run();
                } catch (RuntimeException failed) {
                    log.error("after-commit action failed: {}", failed.toString(), failed);
                } finally {
                    RUNNING_AFTER_COMMIT.remove();
                }
            }
        });
    }
}
