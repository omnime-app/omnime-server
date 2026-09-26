package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;

/** 카탈로그 대역. 캘린더 제공자 하나({@link #APPLE})와 메신저 하나({@link #WEBEX})만 안다. */
final class CalendarProviders implements IntegrationProviderRepository {

    static final String APPLE = "apple_local";
    static final String WEBEX = "webex";

    private static final List<IntegrationProvider> CATALOG = List.of(
            new IntegrationProvider(APPLE, IntegrationProviderKind.CALENDAR, "Apple 캘린더", null, true, null, null, 10),
            new IntegrationProvider(WEBEX, IntegrationProviderKind.MESSENGER, "Webex", null, true, null, null, 0));

    @Override
    public List<IntegrationProvider> findAllByKind(IntegrationProviderKind kind) {
        return CATALOG.stream().filter(provider -> provider.kind() == kind).toList();
    }

    @Override
    public Optional<IntegrationProvider> findByKey(String key) {
        return CATALOG.stream()
                .filter(provider -> provider.key().equals(key))
                .findFirst();
    }
}
