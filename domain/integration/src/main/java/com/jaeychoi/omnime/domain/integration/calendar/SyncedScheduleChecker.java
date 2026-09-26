package com.jaeychoi.omnime.domain.integration.calendar;

import java.util.Collection;
import java.util.UUID;

/**
 * 링크가 가리키는 일정을 그 사용자가 볼 수 있는지 확인한다 — 소유한 일정과 함께하는(공유받은) 일정.
 *
 * <p>일정은 {@code domain:schedule}의 것이고 도메인 모듈끼리는 서로 의존하지 않는다. 엮는 일은
 * {@code app:api}가 한다.
 *
 * <p>외래 키만으로는 부족하다. {@code calendar_sync_links.schedule_id}는 "그 일정이 있는가"만 보고
 * "누가 볼 수 있는가"는 보지 않아서, 남의 일정 id를 실은 링크가 그대로 저장된다. 그러면 (1) 200과 500을
 * 갈라 임의의 UUID가 실재하는지를 물어보는 창구가 되고, (2) 그 일정의 주인이 일정을 지우는 순간
 * CASCADE가 남의 링크를 함께 지운다. 함께하는 일정은 (2)가 바라는 일이다 — 소유자가 지우면 모두의 달력에서 사라진다.
 */
public interface SyncedScheduleChecker {

    /** 그 사용자가 볼 수 없는 id가 하나라도 있으면 예외를 던진다. 없는 것과 남의 것을 구분하지 않는다. */
    void requireReadable(UUID userId, Collection<UUID> scheduleIds);
}
