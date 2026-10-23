package com.jaeychoi.omnime.domain.schedule.port;

import java.util.Collection;
import java.util.UUID;

/**
 * 제목·설명이 새로 생기거나 바뀐 일정을 <b>커밋 뒤에</b> 듣는 자리. 저장소가 부른다.
 *
 * <p>저장소가 부르는 이유는 일정을 만들고 고치는 길이 여럿이기 때문이다(직접 입력, AI 반영, 되돌리기, 캘린더
 * 동기화…). 한 곳에서 부르면 빠뜨릴 길이 없다.
 *
 * <p><b>여기서 난 실패가 저장을 실패시키지 않는다.</b> 커밋은 이미 끝났다. 못 한 일은 채우기 작업이 다시 줍는다.
 */
@FunctionalInterface
public interface ScheduleTextChanges {

    ScheduleTextChanges NONE = (userId, scheduleId) -> {};

    void changed(UUID userId, UUID scheduleId);

    /** 한 사람의 여러 일정이 한 번에 바뀌었다(묶음 저장). 듣는 쪽이 모아서 처리할 수 있게 한 번에 알린다. */
    default void changedAll(UUID userId, Collection<UUID> scheduleIds) {
        scheduleIds.forEach(scheduleId -> changed(userId, scheduleId));
    }
}
