package com.jaeychoi.omnime.domain.notice;

import java.util.Map;
import java.util.UUID;

/** 공지에 묶인 사진들의 크기. */
public interface NoticeImageSizes {

    /** 사진 주소 → 크기. 묶인 사진이 없으면 빈 맵이다. */
    Map<String, NoticeImageSize> ofNotice(UUID noticeId);
}
