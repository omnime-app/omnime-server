package com.jaeychoi.omnime.domain.integration.calendar;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 부르는 계정의 캘린더 동기화 비밀값을 준다. 처음 부르면 만들고, 그다음부터는 같은 값을 준다.
 *
 * <p>앱이 미러를 만들 때마다 필요한 값이라 조회가 실패하면 동기화가 통째로 멈춘다. 그래서 "없으면
 * 400"이 아니라 없을 때 만든다 — 발급을 별도 호출로 두면 그 호출을 놓친 기기가 계속 실패한다.
 *
 * <p>제공자를 확인하지 않는다. 이 값은 계정에 붙지 제공자에 붙지 않는다 — 표시는 우리 일정 id를
 * 서명한 것이고, 그 일정이 어느 외부 캘린더로 나갔는지와 무관하다.
 */
@RequiredArgsConstructor
public class GetCalendarSyncIdentity {

    private final CalendarSyncIdentityRepository identities;
    private final CalendarSyncSecretGenerator secrets;

    /**
     * 만든 값이 아니라 {@link CalendarSyncIdentityRepository#insertIfAbsent}가 돌려준 값을 낸다.
     * 첫 요청 둘이 겹치면 진 쪽이 만든 값은 저장되지 않으므로, 그것을 그대로 돌려주면 기기가 서버에
     * 없는 비밀값으로 서명한다.
     */
    public CalendarSyncIdentity get(UUID userId) {
        return identities
                .findByUserId(userId)
                .orElseGet(() -> identities.insertIfAbsent(new CalendarSyncIdentity(userId, secrets.generate())));
    }
}
