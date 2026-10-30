package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Duration;

/**
 * 계산 설정({@code roster.solver}).
 *
 * @param candidateTimeLimit 대안 하나의 시간 상한(처음 10초 — 실측으로 정한다)
 * @param maxTimeLimit 앱이 요청할 수 있는 대안 하나의 최대 시간("더 오래 찾아보기 최대 1분")
 * @param whatIfTimeLimit WHAT_IF 한 번의 시간 상한
 * @param explainTimeLimit 답이 없을 때 부딪힌 조건을 줄이는 시간
 * @param lease 임차 — 풀이기가 도는 동안 늘린다. 지나면 스윕이 되살린다
 * @param maxAttempts 한 계산을 집는 최대 횟수(죽은 워커에서 되살린 것까지)
 * @param requeueAfter 대기인 채 이만큼 지나면 다시 싣는다
 * @param maxActiveWhatIfs 한 근무표에 동시에 도는 WHAT_IF 수
 */
public record RosterSolveSettings(
        Duration candidateTimeLimit,
        Duration maxTimeLimit,
        Duration whatIfTimeLimit,
        Duration explainTimeLimit,
        Duration lease,
        int maxAttempts,
        Duration requeueAfter,
        int maxActiveWhatIfs) {

    public RosterSolveSettings {
        if (candidateTimeLimit.isNegative()
                || candidateTimeLimit.isZero()
                || maxTimeLimit.compareTo(candidateTimeLimit) < 0
                || lease.isZero()
                || maxAttempts < 1
                || maxActiveWhatIfs < 1) {
            throw new IllegalArgumentException("invalid roster solver settings");
        }
    }

    public static RosterSolveSettings defaults() {
        return new RosterSolveSettings(
                Duration.ofSeconds(10),
                Duration.ofSeconds(60),
                Duration.ofSeconds(5),
                Duration.ofSeconds(10),
                Duration.ofSeconds(30),
                3,
                Duration.ofSeconds(30),
                5);
    }

    /** 계산이 고르지 않으면 쓰는 대안 하나의 시간(초). */
    public int defaultTimeLimitSeconds() {
        return (int) candidateTimeLimit.toSeconds();
    }
}
