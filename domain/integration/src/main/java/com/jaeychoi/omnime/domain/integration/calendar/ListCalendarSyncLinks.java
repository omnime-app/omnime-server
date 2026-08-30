package com.jaeychoi.omnime.domain.integration.calendar;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;

import lombok.RequiredArgsConstructor;

/**
 * 앱이 대조를 시작하며 읽는 목록. 우리 테이블만 읽으므로 외부를 부르지 않는다.
 *
 * <p>제공자별로 나눠 읽는 이유는 대조가 제공자 단위이기 때문이다. 애플 캘린더를 맞추는 중에 구글
 * 링크까지 받으면 앱은 그것을 "외부에 없는 링크"로 보고 지운다.
 *
 * <p>제공자를 확인하는 이유는 조회와 저장이 같은 답을 내야 해서다. 저장만 막으면 메신저 키로 조회한
 * 앱이 빈 목록을 받고 "아직 안 맞췄다"로 읽는다.
 */
@RequiredArgsConstructor
public class ListCalendarSyncLinks {

    private final IntegrationProviderRepository providers;
    private final CalendarSyncLinkRepository links;

    public List<CalendarSyncLink> list(UUID userId, String providerKey) {
        providers
                .findByKey(providerKey)
                .orElseThrow(() -> new IntegrationProviderNotFoundException(providerKey))
                .requireKind(IntegrationProviderKind.CALENDAR);

        return links.findAllByUserIdAndProviderKey(userId, providerKey);
    }
}
