package com.jaeychoi.omnime.domain.admin.notice.image;

import java.util.List;

/** 마크다운 본문에 적힌 사진 주소들. 적힌 차례대로, 겹치면 한 번만. */
public interface NoticeImageReferences {

    List<String> imageUrlsIn(String markdown);
}
