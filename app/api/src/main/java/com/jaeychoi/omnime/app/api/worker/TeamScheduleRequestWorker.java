package com.jaeychoi.omnime.app.api.worker;

import java.time.Duration;
import java.util.Optional;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.TeamProperties;
import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.schedule.team.expiry.ExpireTeamScheduleRequests;
import com.jaeychoi.omnime.domain.schedule.team.expiry.TeamScheduleRequestLock;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 답 없이 그 시각이 지난 모임 일정 응답을 회차마다 닫는다({@link ExpireTeamScheduleRequests}) — 참여 요청·참여 신청·다시 묻기. 알림은
 * 없다.
 *
 * <p><b>여러 대가 떠 있어도 한 회차에 한 대만 돈다.</b> 잠금을 못 잡으면 이번 회차를 거른다. 잠금이 수명을 넘겨 풀려 두 대가 겹쳐도
 * 닫기는 아직 기다리는 줄에만 먹으므로 같은 줄을 두 번 닫지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TeamScheduleRequestWorker {

    /** 한 회차가 걸리는 시간보다 넉넉히. 넘기면 다음 회차가 겹쳐 돌 뿐 틀리지는 않는다. */
    static final Duration LOCK_TTL = Duration.ofMinutes(10);

    private final ExpireTeamScheduleRequests expire;
    private final TeamScheduleRequestLock lock;
    private final TeamProperties team;

    @Scheduled(fixedDelayString = "${team.schedule-requests.interval}")
    void expire() {
        Optional<String> token;
        try {
            token = lock.tryAcquire(LOCK_TTL);
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("team schedule request expiry skipped, lock unavailable: {}", failure.toString());
            return;
        }
        if (token.isEmpty()) {
            WorkerRun.skippedLock();
            return;
        }
        try {
            int count = expire.expireDue(team.scheduleRequests().batchSize());
            WorkerRun.processed(count);
            if (count > 0) {
                log.info("team schedule request expiry closed {} requests", count);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("team schedule request expiry failed: {}", failure.toString(), failure);
        } finally {
            release(token.get());
        }
    }

    private void release(String token) {
        try {
            lock.release(token);
        } catch (RuntimeException failure) {
            // 못 풀어도 수명이 지나면 풀린다. 다음 회차가 조금 늦어질 뿐이다.
            log.warn("team schedule request lock was not released: {}", failure.toString());
        }
    }
}
