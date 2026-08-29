package com.jaeychoi.omnime.domain.notice;

import java.time.Clock;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetNotice {

    private final NoticeRepository notices;
    private final Clock clock;

    public Notice byId(UUID id) {
        return notices.findPublishedById(id, clock.instant()).orElseThrow(() -> new NoticeNotFoundException(id));
    }
}
