package com.jaeychoi.omnime.domain.notice;

import java.time.Clock;
import java.util.UUID;

public class GetNotice {

    private final NoticeRepository notices;
    private final Clock clock;

    public GetNotice(NoticeRepository notices, Clock clock) {
        this.notices = notices;
        this.clock = clock;
    }

    public Notice byId(UUID id) {
        return notices.findPublishedById(id, clock.instant()).orElseThrow(() -> new NoticeNotFoundException(id));
    }
}
