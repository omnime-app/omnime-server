package com.jaeychoi.omnime.domain.admin.notice.image;

import com.jaeychoi.omnime.support.common.DomainException;

/** 본문의 사진이 우리 저장소 것이 아니다. 다른 사이트 사진은 지워지거나 바뀌어도 알 수 없고, 사진을 여는 사용자의 접속 정보가 그 사이트로 간다. */
public class ForeignNoticeImageException extends DomainException {

    public ForeignNoticeImageException(String url) {
        super("Notice image is not ours: " + url);
    }
}
