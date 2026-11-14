package com.jaeychoi.omnime.app.api.worker;

import java.util.function.IntUnaryOperator;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.TeamProperties;
import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.team.lifecycle.AdvanceTeamLifecycle;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 시간이 모임을 움직이는 일을 회차마다 차례로 돌린다 — 곧 끝남 알림, 끝나는 날(끝남·삭제 대기), 완전 삭제
 * ({@link AdvanceTeamLifecycle}).
 *
 * <p><b>여러 대가 함께 돈다. 회차 잠금은 없다.</b> 모임마다 행을 {@code FOR UPDATE SKIP LOCKED}로 잡고 다시 읽은 뒤에만 바꾼다 — 남이
 * 잡은 모임은 기다리지 않고 건너뛰고(다음 회차가 본다), 곧 끝남 알림은 모임 행에 적은 표시와 발송 원장({@code push_deliveries})이 한
 * 번만 통과시킨다.
 *
 * <p>한 단계가 실패해도 다른 단계는 돈다. 단계 안에서 모임 하나의 실패는 유스케이스가 삼킨다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TeamLifecycleWorker {

    private final AdvanceTeamLifecycle lifecycle;
    private final TeamProperties team;

    @Scheduled(fixedDelayString = "${team.lifecycle.interval}")
    void advance() {
        int batchSize = team.lifecycle().batchSize();
        run("noticed ending of", lifecycle::noticeEnding, batchSize);
        run("ended", lifecycle::endDue, batchSize);
        run("purged", lifecycle::purgeDue, batchSize);
    }

    private void run(String outcome, IntUnaryOperator step, int batchSize) {
        try {
            int count = step.applyAsInt(batchSize);
            WorkerRun.processed(count);
            if (count > 0) {
                log.info("team lifecycle {} {} teams", outcome, count);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("team lifecycle failed before it {} teams: {}", outcome, failure.toString(), failure);
        }
    }
}
