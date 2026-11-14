package com.jaeychoi.omnime.app.api.worker;

import java.util.function.IntUnaryOperator;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.TeamProperties;
import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdvanceTimePolls;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 시간이 시간 투표를 움직이는 일을 회차마다 차례로 돌린다 — 마감 시각이 지난 투표 마감, 첫 후보가 시작한 투표 닫기, 마감 뒤 정하지 않은
 * 투표의 만든 사람에게 하루 한 번 "확정해 주세요"({@link AdvanceTimePolls}).
 *
 * <p><b>여러 대가 함께 돈다. 회차 잠금은 없다.</b> 줄마다 투표 행을 {@code FOR UPDATE SKIP LOCKED}로 잡고 다시 읽은 뒤 상태를 바꾸고,
 * 알림은 커밋 뒤에 발송 원장({@code push_deliveries})을 지나 나간다 — 남이 잡은 줄은 건너뛰고, 남이 이미 바꾼 줄은 다시 읽은 상태가
 * 막고, 그래도 겹친 알림은 원장이 막는다. 예전의 Redis 회차 잠금은 헛수고만 줄였는데, 잠금을 못 잡으면 회차를 통째로 걸러 알림이 늦었다.
 *
 * <p>한 단계가 실패해도 다른 단계는 돈다. 단계 안에서 투표 하나의 실패는 유스케이스가 삼킨다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TeamTimePollWorker {

    private final AdvanceTimePolls polls;
    private final TeamProperties team;

    @Scheduled(fixedDelayString = "${team.time-polls.interval}")
    void advance() {
        int batchSize = team.timePolls().batchSize();
        run("closed", polls::closeDue, batchSize);
        run("expired", polls::expireDue, batchSize);
        run("nudged", polls::nudgeDue, batchSize);
    }

    private void run(String outcome, IntUnaryOperator step, int batchSize) {
        try {
            int count = step.applyAsInt(batchSize);
            WorkerRun.processed(count);
            if (count > 0) {
                log.info("team time polls {} {} polls", outcome, count);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("team time polls failed before it {} polls: {}", outcome, failure.toString(), failure);
        }
    }
}
