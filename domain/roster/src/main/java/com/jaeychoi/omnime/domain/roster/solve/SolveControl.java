package com.jaeychoi.omnime.domain.roster.solve;

/**
 * 풀이기가 도는 동안 바깥과 잇는 줄. 풀이기는 이것을 짧은 간격으로 부른다 — 부를 때마다 계산 한 번의 임차(lease)가 늘고, 그사이 계산이
 * 취소·덮어쓰기됐으면 참을 돌려 풀이기가 멈춘다(설계 5절 "취소·덮어쓰기").
 */
@FunctionalInterface
public interface SolveControl {

    SolveControl NEVER = () -> false;

    /** @return 멈춰야 하면 참 */
    boolean stopRequested();
}
