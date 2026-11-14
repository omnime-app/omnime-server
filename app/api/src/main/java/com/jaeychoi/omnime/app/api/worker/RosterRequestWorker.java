package com.jaeychoi.omnime.app.api.worker;

import java.util.function.IntUnaryOperator;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.RosterProperties;
import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.roster.request.AdvanceRosterRequests;
import com.jaeychoi.omnime.domain.roster.swap.ExpireRosterSwaps;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 시간이 근무표를 움직이는 일을 회차마다 차례로 돌린다 — 마감 시각이 지난 근무표 닫기(다듬기로, 모임장에게 알림), 마감까지 하루가 남은
 * 근무표의 "내일 마감돼요"({@link AdvanceRosterRequests}), 마감이 지난 근무 바꾸기 닫기(EXPIRED, "시간이 지나 근무 바꾸기가 닫혔어요.",
 * {@link ExpireRosterSwaps}). 닫기가 먼저다 — 이미 마감이 지난 근무표에 "내일 마감돼요"를 보내지 않는다.
 *
 * <p><b>여러 대가 함께 돈다. 회차 잠금은 없다.</b> 줄마다 근무표 행을 {@code FOR UPDATE SKIP LOCKED}로 잡고 다시 읽은 뒤 조건부로
 * 바꾸며(상태 넘김·근무표의 알림 표시·요청의 상태), 알림은 커밋 뒤에 발송 원장({@code push_deliveries})을 지나 나간다. 재전송 큐는 없다 —
 * 상태와 알림 열쇠가 같은 알림을 막는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RosterRequestWorker {

    private final AdvanceRosterRequests requests;
    private final ExpireRosterSwaps swaps;
    private final RosterProperties roster;

    @Scheduled(fixedDelayString = "${roster.requests.interval}")
    void advance() {
        int batchSize = roster.requests().batchSize();
        run("closed", requests::closeDue, batchSize);
        run("reminded of the deadline", requests::notifyDue, batchSize);
        expireSwaps(batchSize);
    }

    private void run(String outcome, IntUnaryOperator step, int batchSize) {
        try {
            int count = step.applyAsInt(batchSize);
            WorkerRun.processed(count);
            if (count > 0) {
                log.info("roster requests {} {} rosters", outcome, count);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("roster requests failed before it {} rosters: {}", outcome, failure.toString(), failure);
        }
    }

    private void expireSwaps(int batchSize) {
        try {
            int count = swaps.expireDue(batchSize);
            WorkerRun.processed(count);
            if (count > 0) {
                log.info("roster swaps expired {}", count);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("roster swap expiry failed: {}", failure.toString(), failure);
        }
    }
}
