package com.jaeychoi.omnime.domain.integration.calendar;

import java.util.Collection;
import java.util.UUID;

/**
 * 링크가 가리키는 일정이 실제로 그 사용자의 것인지 확인한다.
 *
 * <p>일정은 {@code domain:schedule}의 것이고 도메인 모듈끼리는 서로 의존하지 않는다. 엮는 일은
 * {@code app:api}가 한다.
 *
 * <p>외래 키만으로는 부족하다. {@code calendar_sync_links.schedule_id}는 "그 일정이 있는가"만 보고
 * "누구의 것인가"는 보지 않아서, 남의 일정 id를 실은 링크가 그대로 저장된다. 그러면 (1) 200과 500을
 * 갈라 임의의 UUID가 실재하는지를 물어보는 창구가 되고, (2) 그 일정의 주인이 일정을 지우는 순간
 * CASCADE가 남의 링크를 함께 지운다.
 */
public interface SyncedScheduleChecker {

    /** 그 사용자의 일정이 아닌 id가 하나라도 있으면 예외를 던진다. 없는 것과 남의 것을 구분하지 않는다. */
    void requireOwned(UUID userId, Collection<UUID> scheduleIds);
}
