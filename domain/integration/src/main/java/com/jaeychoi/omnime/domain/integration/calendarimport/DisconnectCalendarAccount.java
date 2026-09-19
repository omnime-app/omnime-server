package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarAccountNotFoundException;

import lombok.RequiredArgsConstructor;

/**
 * 가져오기 연결을 끊는다. 가져온 일정과 대응표, 저장한 자격을 함께 지운다.
 *
 * <p>일정을 남기지 않는 이유는 그것이 읽기 전용이기 때문이다. 원본을 더는 따라가지 못하는 일정은
 * 틀린 채로 남고, 사용자는 그것을 고칠 수도 지울 수도 없다. 원본(네이버의 예약)은 건드리지 않는다.
 */
@RequiredArgsConstructor
public class DisconnectCalendarAccount {

    private final CalendarAccountRepository accounts;
    private final CalendarSyncLinkRepository links;
    private final ImportedEventWriter writer;

    public void disconnect(UUID userId, String providerKey) {
        CalendarAccount account = accounts.findByUserIdAndProviderKey(userId, providerKey)
                .orElseThrow(() -> new CalendarAccountNotFoundException(providerKey));

        // 계정을 먼저 지운다. 그 사이 도는 동기화는 끝에서 계정이 없는 것을 보고 자기가 만든 것을 치운다.
        accounts.deleteById(account.id());
        writer.deleteAll(userId, providerKey);
        links.deleteAllByUserIdAndProviderKey(userId, providerKey);
    }
}
