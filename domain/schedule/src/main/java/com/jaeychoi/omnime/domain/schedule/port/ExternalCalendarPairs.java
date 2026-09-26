package com.jaeychoi.omnime.domain.schedule.port;

import java.util.Collection;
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
     * 그 제공자와의 짝을 정리한다 — 한 트랜잭션(부르는 쪽의 것이 있으면 그 안)에서.
     *
     * <ol>
     *   <li>지운다: 짝지어진 일정 중 가져온 사본으로 적힌 것과 {@code importedScheduleIds}에 든 것. 함께하는 사람이 있어도
     *       지운다. 딸린 것(알림·하위 작업·체크·회차 예외·함께하는 사람)은 외래 키가 함께 지운다 — 한 건 삭제와 같다.
     *   <li>짝을 푼다: 남은 짝지어진 일정. 방향도 함께 풀고, 부분 수정처럼 {@code version}을 올린다.
     * </ol>
     *
     * <p>목록의 id 중 이 사용자의 그 제공자 짝이 아닌 것은 건너뛴다. 읽기 전용 일정(서버가 가져온 것)은 지우지 않고 짝만
     * 푼다 — 한 건 삭제({@code DeleteSchedule})가 막는 일정이다.
     */
    Release release(UUID userId, String provider, Collection<UUID> importedScheduleIds);

    /**
     * 짝 하나.
     *
     * @param imported 외부 원본을 가져온 사본인가({@code ExternalCalendarLink#imported()})
     * @param shared 함께하는 사람이 한 명이라도 있는가. 지우면 그 사람들의 달력에서도 사라진다
     */
    record Pair(UUID scheduleId, String eventId, boolean imported, boolean shared) {}

    /**
     * @param deletedShared 지운 것 중 함께하는 사람이 있던 것
     * @param pairedScheduleIds 정리하기 전에 짝지어져 있던 일정 id 전부(지운 것과 짝만 푼 것), id 순
     */
    record Release(int deleted, int deletedShared, int unpaired, List<UUID> pairedScheduleIds) {}
}
