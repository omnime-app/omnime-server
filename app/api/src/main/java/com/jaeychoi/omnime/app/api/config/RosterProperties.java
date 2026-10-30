package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.roster.solve.RosterSolveSettings;

/**
 * 근무표 설정({@code roster}). 크기 상한은 요금제 설정({@link PlanProperties#roster()})에 있다.
 *
 * @param requests 신청 받기 정기 작업(마감 하루 전·마감)
 * @param solver 계산(풀이기) — 워커 자리 수·시간 상한·임차·스윕
 */
@ConfigurationProperties(prefix = "roster")
public record RosterProperties(Requests requests, Solver solver) {

    /**
     * @param interval 정기 작업 회차 사이
     * @param batchSize 한 번에 읽어 볼 근무표 수
     */
    public record Requests(Duration interval, int batchSize) {}

    /**
     * @param concurrency 인스턴스당 동시에 도는 계산 수(해석 잡과 따로)
     * @param warmUpOnStart 기동 때 풀이기를 데운다(readiness의 solverWarmUp). 빈({@code SolverWarmUp})이 직접 읽는다
     */
    public record Solver(
            int concurrency,
            Duration candidateTimeLimit,
            Duration maxTimeLimit,
            Duration whatIfTimeLimit,
            Duration explainTimeLimit,
            Duration lease,
            int maxAttempts,
            Duration requeueAfter,
            int maxActiveWhatIfs,
            Duration sweepInterval,
            boolean warmUpOnStart) {}

    RosterSolveSettings toSolveSettings() {
        return new RosterSolveSettings(
                solver.candidateTimeLimit(),
                solver.maxTimeLimit(),
                solver.whatIfTimeLimit(),
                solver.explainTimeLimit(),
                solver.lease(),
                solver.maxAttempts(),
                solver.requeueAfter(),
                solver.maxActiveWhatIfs());
    }
}
