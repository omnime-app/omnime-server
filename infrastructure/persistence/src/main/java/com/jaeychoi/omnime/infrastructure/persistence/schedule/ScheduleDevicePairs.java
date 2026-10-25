package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;

/**
 * 일정과 기기 캘린더(아이폰)의 짝을 {@code calendar_event_links}(기기 연결의 이어진 이음)에 읽고 쓴다. 일정 저장과 같은
 * 트랜잭션에서 저장소가 부른다 — 짝은 일정 행의 칸이 아니다.
 *
 * <p>일정 하나는 기기 연결마다 이음 하나, 바깥 일정 하나는 연결마다 일정 하나다(두 유일 제약). 남이 가진 바깥 일정을 가져가려 하면
 * 쓰기가 실패한다 — 옛 일정 표의 유일 인덱스와 같은 판정이다.
 */
interface ScheduleDevicePairs {

    /**
     * 그 일정의 짝을 이것으로 맞춘다. 짝이 없으면 기기 이음을 모두 지운다. 같은 바깥 일정을 다시 적으면 이음은 그대로 두고
     * 방향만 맞춘다. 기기 연결이 없으면 만든다.
     *
     * @throws IllegalArgumentException 제공자 목록에 없는 제공자이거나 서버가 읽는 캘린더의 제공자다 — 기기 짝이 아니다
     */
    void syncDevicePair(UUID scheduleId, UUID userId, ExternalCalendarLink pair);

    /** 그 사람의 기기 짝 중 이 제공자·바깥 일정을 가진 일정. */
    Optional<UUID> findScheduleIdByDevicePair(UUID userId, String provider, String eventId);

    /** 그 사람의 기기 짝 중 이 바깥 일정들을 가진 일정들. 제공자는 부르는 쪽이 견준다. */
    List<UUID> findScheduleIdsByDeviceEvents(UUID userId, Collection<String> eventIds);
}
