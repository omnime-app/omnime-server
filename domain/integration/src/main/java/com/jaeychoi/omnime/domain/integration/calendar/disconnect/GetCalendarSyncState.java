package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;

import lombok.RequiredArgsConstructor;

/**
 * 기기가 대조 전에 묻는 끄기 세대. 한 번도 끈 적 없으면 세대 0이다 — "없음"을 404로 두면 켜기만 한 기기가 대조할 때마다
 * 실패를 받고, 통신 실패와 가르지 못해 대조를 넘긴다.
 */
@RequiredArgsConstructor
public class GetCalendarSyncState {

    private final IntegrationProviderRepository providers;
    private final CalendarSyncStateRepository states;

    public CalendarSyncState get(UUID userId, String providerKey) {
        providers
                .findByKey(providerKey)
                .orElseThrow(() -> new IntegrationProviderNotFoundException(providerKey))
                .requireKind(IntegrationProviderKind.CALENDAR);
        return states.find(userId, providerKey).orElseGet(() -> CalendarSyncState.initial(userId, providerKey));
    }
}
