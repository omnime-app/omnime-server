package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface CalendarSyncStateRepository {

    /** 한 번도 끈 적 없으면 비어 있다. */
    Optional<CalendarSyncState> find(UUID userId, String providerKey);

    /**
     * 세대를 1 올리고 끈 시각을 적은 뒤 저장된 값을 돌려준다. 행이 없으면 세대 1로 만든다.
     *
     * <p>읽고 나서 쓰면 두 기기가 동시에 끌 때 둘 다 같은 세대를 읽고 같은 값을 써서 한 번의 끄기가 사라진다. 한 문장의
     * upsert로 올린다.
     */
    CalendarSyncState advance(UUID userId, String providerKey, Instant disconnectedAt);
}
