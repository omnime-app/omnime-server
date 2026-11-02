package com.jaeychoi.omnime.domain.admin.catalog;

import java.util.List;

/** "분류 안 된 이벤트" 칸 — 카탈로그 밖 이벤트, 건수가 많은 순. */
public record UnclassifiedEvents(List<UnclassifiedEvent> events) {

    public UnclassifiedEvents {
        events = List.copyOf(events);
    }
}
