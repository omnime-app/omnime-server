package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarAccountNotFoundException;

import lombok.RequiredArgsConstructor;

/** 설정 화면이 여는 조회. 우리 테이블만 읽으므로 외부를 부르지 않는다. */
@RequiredArgsConstructor
public class GetCalendarAccount {

    private final CalendarAccountRepository accounts;

    public CalendarAccount get(UUID userId, String providerKey) {
        return accounts.findByUserIdAndProviderKey(userId, providerKey)
                .orElseThrow(() -> new CalendarAccountNotFoundException(providerKey));
    }
}
