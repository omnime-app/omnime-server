package com.jaeychoi.omnime.domain.schedule.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 한 외부 캘린더 제공자와 짝지어진 이 사용자의 일정들. 캘린더 동기화를 끌 때 쓴다 — 무엇을 지우고 무엇의 짝만 풀지 세고,
 * 실제로 그렇게 한다.
 *
 * <p><b>소유한 일정만 다룬다.</b> 함께하는 사람에게는 짝이 비어 보이고(그 짝은 소유자 기기의 것이다), 그 사람의 동기화가 남의
 * 일정을 지울 수 있으면 안 된다.
 */
public interface ExternalCalendarPairs {

    /**
     * 그 제공자와 짝지어진 일정을 일정 id 오름차순으로 {@code after} 뒤에서 최대 {@code limit}개. id 순인 것은 목록이 아니라
     * 훑기이기 때문이다 — 시각 순이면 훑는 사이 고친 일정이 앞뒤로 옮겨 다니며 빠지거나 두 번 나온다.
     */
    List<Pair> page(UUID userId, String provider, Optional<UUID> after, int limit);

    /**
     * 짝 하나.
     *
     * @param imported 외부 원본을 가져온 사본인가({@code ExternalCalendarLink#imported()})
     * @param shared 함께하는 사람이 한 명이라도 있는가. 지우면 그 사람들의 달력에서도 사라진다
     */
    record Pair(UUID scheduleId, String eventId, boolean imported, boolean shared) {}
}
