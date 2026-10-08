package com.jaeychoi.omnime.domain.admin.team;

import java.util.List;

/**
 * 모임 현황(서버 표, 지금 시점). 앱 이벤트가 아니라 모임 표에서 센 진실값이다.
 *
 * @param activeTeams 진행 중인 모임(숨긴 것 제외)
 * @param hiddenTeams 운영자가 숨긴 모임
 * @param memberCountDistribution 진행 중인 모임의 멤버 수(모임장 포함) 분포 — 1·2·3-5·6-9·10+
 * @param teamsWithScheduleLast7Days 최근 7일 안에 시작하는 모임 일정이 있었거나 있는 진행 중인 모임
 * @param usersAtTeamLimit 모임 수가 무료 한도({@code freeTeamLimit})에 닿은 사람(신청 중 포함)
 */
public record TeamStats(
        long activeTeams,
        long archivedTeams,
        long pendingDeleteTeams,
        long hiddenTeams,
        List<Bucket> memberCountDistribution,
        long teamsWithScheduleLast7Days,
        int freeTeamLimit,
        long usersAtTeamLimit) {

    public TeamStats {
        memberCountDistribution = List.copyOf(memberCountDistribution);
    }

    public record Bucket(String label, long teams) {}
}
