package com.jaeychoi.omnime.domain.admin.team;

import java.time.Instant;

/** 모임 현황을 모임 표에서 센다. */
public interface TeamStatsRepository {

    TeamStats count(Instant now, int freeTeamLimit, boolean excludeTestUsers);
}
