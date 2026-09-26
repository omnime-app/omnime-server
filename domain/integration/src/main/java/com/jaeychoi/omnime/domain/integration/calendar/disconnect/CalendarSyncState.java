package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import java.time.Instant;
import java.util.UUID;

/**
 * 한 사용자·제공자의 끄기 세대. 동기화를 끌 때마다 1씩 오른다. 기기는 켤 때의 세대를 기억하고, 대조를 시작할 때와 삭제를
 * 외부 캘린더에 전파하기 직전에 서버 세대와 견준다 — 커졌으면 다른 기기가 동기화를 끄고 양쪽을 정리한 것이므로, 그 정리를
 * "사용자가 지웠다"로 읽어 반대편 원본을 지우지 않도록 멈춘다.
 *
 * @param disconnectedAt 마지막으로 끈 서버 시각. 한 번도 끈 적 없으면 비어 있다
 */
public record CalendarSyncState(UUID userId, String providerKey, long generation, Instant disconnectedAt) {

    /** 한 번도 끈 적 없는 상태. 행이 없는 것과 같다 — 켜기만 한 기기가 기억할 값이 0이다. */
    public static CalendarSyncState initial(UUID userId, String providerKey) {
        return new CalendarSyncState(userId, providerKey, 0, null);
    }
}
