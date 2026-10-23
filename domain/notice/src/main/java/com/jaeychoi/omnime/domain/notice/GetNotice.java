package com.jaeychoi.omnime.domain.notice;

import java.time.Clock;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetNotice {

    private final NoticeRepository notices;
    private final NoticeImageSizes imageSizes;
    private final NoticeBodyReader bodyReader;
    private final Clock clock;

    public NoticeDetail byId(UUID id) {
        Notice notice =
                notices.findPublishedById(id, clock.instant()).orElseThrow(() -> new NoticeNotFoundException(id));
        return new NoticeDetail(notice, bodyReader.read(notice.content(), imageSizes.ofNotice(id)));
    }
}
