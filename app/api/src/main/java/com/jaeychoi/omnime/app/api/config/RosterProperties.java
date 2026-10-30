package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveSettings;

/**
 * 근무표 설정({@code roster}).
 *
 * @param limits 근무표 하나의 크기 상한(S7)
 * @param requests 신청 받기 정기 작업(마감 하루 전·마감)
 * @param solver 계산(풀이기) — 워커 자리 수·시간 상한·임차·스윕
 */
@ConfigurationProperties(prefix = "roster")
public record RosterProperties(Limits limits, Requests requests, Solver solver) {

    /**
     * @param maxMembers 근무할 멤버 수
     * @param maxMemberDays 근무할 멤버 수 × 기간 일수
     * @param maxPeriodDays 기간 일수
     */
    public record Limits(int maxMembers, int maxMemberDays, int maxPeriodDays) {}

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

    RosterLimits toLimits() {
        return new RosterLimits(limits.maxMembers(), limits.maxMemberDays(), limits.maxPeriodDays());
    }
}
