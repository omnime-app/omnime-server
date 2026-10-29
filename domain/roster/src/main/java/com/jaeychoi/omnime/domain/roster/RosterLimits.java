package com.jaeychoi.omnime.domain.roster;

/**
 * 근무표 크기의 상한. 설정값이다(S7) — 풀이기 실측 뒤 올릴 수 있다.
 *
 * @param maxMembers 근무표 하나의 근무할 멤버 수
 * @param maxMemberDays 근무할 멤버 수 × 기간 일수. 기간이 길면 계산 변수가 그만큼 늘어 한 번 더 막는다
 * @param maxPeriodDays 기간 일수(Q2)
 */
public record RosterLimits(int maxMembers, int maxMemberDays, int maxPeriodDays) {

    public RosterLimits {
        if (maxMembers < 1 || maxMemberDays < 1 || maxPeriodDays < 1) {
            throw new IllegalArgumentException("roster limits must be positive");
        }
    }
}
