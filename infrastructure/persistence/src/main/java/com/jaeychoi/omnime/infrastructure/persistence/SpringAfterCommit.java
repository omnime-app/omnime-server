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
 */
@Slf4j
final class SpringAfterCommit implements AfterCommit {

    @Override
    public void run(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            // 미룰 커밋이 없다. 여기서 넘어가면 트랜잭션 없는 호출부에서 이 일이 통째로 사라진다.
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    action.run();
                } catch (RuntimeException failed) {
                    log.error("after-commit action failed: {}", failed.toString(), failed);
                }
            }
        });
    }
}
