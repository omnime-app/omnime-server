package com.jaeychoi.omnime.domain.integration.calendar;

import java.util.Optional;
import java.util.UUID;

public interface CalendarSyncIdentityRepository {

    Optional<CalendarSyncIdentity> findByUserId(UUID userId);

    /**
     * 계정에 비밀값이 없으면 넣고, 이미 있으면 넣지 않는다. 어느 쪽이든 <b>저장된</b> 것을 돌려준다.
     *
     * <p>읽고 나서 넣는 것으로는 부족하다. 앱이 처음 뜨며 이 값을 받아 가는데, 기기 두 대나 재시도가
     * 겹치면 둘 다 읽기에서 "없음"을 보고 둘 다 넣는다. 그때 계정 하나에 비밀값이 둘이 되면 한쪽
     * 기기가 서명한 미러를 다른 쪽이 남의 것으로 읽는다 — 애초에 막으려던 그 상황이다. 판정은 계정당
     * 한 행이라는 제약이 하고, 진 쪽은 자기가 만든 값을 버리고 이긴 값을 받아 간다.
     */
    CalendarSyncIdentity insertIfAbsent(CalendarSyncIdentity identity);

    /**
     * 그 계정의 서명 비밀값을 버린다. 없으면 조용히 아무 일도 하지 않는다.
     *
     * <p>기록이 아니라 열쇠다. 남겨 두면 그것으로 서명한 미러 요청이 탈퇴 뒤에도 계속 통과한다.
     */
    void deleteByUserId(UUID userId);
}
