package com.jaeychoi.omnime.domain.admin.catalog;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * "분류 안 된 이벤트" — 카탈로그에 없는데 들어온 이벤트의 이름과 건수만. 수집은 이것들도 받으므로(옛 앱·새 앱의 새 이벤트) 카탈로그에 한 줄을
 * 더하면 바로 이벤트 탐색으로 옮겨 간다.
 */
@RequiredArgsConstructor
public class GetUnclassifiedEvents {

    private final EventCatalog catalog;
    private final UnclassifiedEventRepository events;

    public UnclassifiedEvents of(MetricWindow window, EventFilter filter) {
        return new UnclassifiedEvents(events.countOutside(catalog.names(), window, filter));
    }
}
