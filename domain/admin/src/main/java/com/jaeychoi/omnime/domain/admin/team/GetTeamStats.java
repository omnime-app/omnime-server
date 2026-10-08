package com.jaeychoi.omnime.domain.admin.team;

import java.time.Clock;

import lombok.RequiredArgsConstructor;

/** 모임 현황 — 지금 모임이 몇 개고 얼마나 살아 있나. 한도는 무료 요금제의 모임 수다(요금제를 모르는 이 모듈은 숫자만 받는다). */
@RequiredArgsConstructor
public class GetTeamStats {

    private final TeamStatsRepository stats;
    private final int freeTeamLimit;
    private final Clock clock;

    public TeamStats now(boolean excludeTestUsers) {
        return stats.count(clock.instant(), freeTeamLimit, excludeTestUsers);
    }
}
