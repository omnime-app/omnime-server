package com.jaeychoi.omnime.domain.notice;

import java.time.Clock;

public class ListNotices {

    private final NoticeRepository notices;
    private final Clock clock;

    public ListNotices(NoticeRepository notices, Clock clock) {
        this.notices = notices;
        this.clock = clock;
    }

    public PageResult<NoticeSummary> list(PageRequest pageRequest) {
        return notices.findPublished(pageRequest, clock.instant());
    }
}
