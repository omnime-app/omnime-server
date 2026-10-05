package com.jaeychoi.omnime.domain.schedule.team.list;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 아직 멤버가 아닌 사람에게 알려 주는 모임의 앞으로 일정 수 — 가입 신청 중 시트와 초대 미리보기가 흐린 카드 위에 싣는다. 수만 준다: 제목·장소·
 * 시각은 모임 안의 정보라 보내지 않는다.
 *
 * <p>멤버 모두에게 보낸 일정만 센다 — 고른 멤버에게만 보낸 일정은 신청을 받지 않는 일정이라 밖에 알릴 까닭이 없다. "앞으로"는 모임 일정
 * 목록의 예정 갈래와 같은 뜻이다({@link TeamScheduleQueries#openUpcomingCountsIn}). 숨긴 일정(삭제 대기 모임)은 세지 않는다.
 */
@RequiredArgsConstructor
public class CountOpenUpcomingTeamSchedules {

    private final TeamScheduleQueries queries;
    private final Clock clock;

    /** 모임마다의 수. 하나도 없는 모임은 결과에 없다. 모임 수와 상관없이 한 번에 센다. */
    public Map<UUID, Integer> of(Collection<UUID> teamIds) {
        if (teamIds.isEmpty()) {
            return Map.of();
        }
        return queries.openUpcomingCountsIn(teamIds, OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
    }
}
