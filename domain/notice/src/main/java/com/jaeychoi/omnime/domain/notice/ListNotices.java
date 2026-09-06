package com.jaeychoi.omnime.domain.notice;

import java.time.Clock;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class ListNotices {

    private final NoticeRepository notices;
    private final Clock clock;

    public PageResult<NoticeSummary> list(PageRequest pageRequest) {
        return notices.findPublished(pageRequest, clock.instant());
    }
}
