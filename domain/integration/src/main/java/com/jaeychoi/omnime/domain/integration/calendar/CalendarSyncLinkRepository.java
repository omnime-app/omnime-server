package com.jaeychoi.omnime.domain.integration.calendar;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface CalendarSyncLinkRepository {

    /** {@code externalEventId} 오름차순. 앱이 외부 일정과 집합으로 대조하므로 순서가 정해져 있어야 한다. */
    List<CalendarSyncLink> findAllByUserIdAndProviderKey(UUID userId, String providerKey);

    /**
     * {@code (userId, providerKey, externalEventId)}가 이미 있으면 갱신하고 없으면 넣는다. 읽고 나서
     * 넣는 것으로는 부족하다 — 이 대응표를 서버로 옮기는 이유가 같은 계정의 여러 기기이고, 두 기기가
     * 같은 순간에 같은 외부 일정을 올리면 읽기와 쓰기 사이에서 둘 다 "없음"을 보고 둘 다 넣는다.
     * 판정은 유니크 제약이 한다.
     */
    void upsertAll(Collection<CalendarSyncLink> links);

    /**
     * 남의 링크와 없는 id는 조용히 지나간다. 앱이 미러를 지운 뒤 정리하는 호출이라 두 번 불려도 같은
     * 결과여야 하고, "이미 없다"는 실패가 아니다.
     */
    void deleteAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    /** 그 제공자의 대응표를 버린다. 서버가 가져오는 캘린더의 연결을 끊을 때 쓴다. */
    void deleteAllByUserIdAndProviderKey(UUID userId, String providerKey);

    /** 그 사용자의 대응표를 통째로 버린다. 탈퇴 정리가 쓰는 자리라 id를 고르지 않는다. */
    void deleteAllByUserId(UUID userId);
}
