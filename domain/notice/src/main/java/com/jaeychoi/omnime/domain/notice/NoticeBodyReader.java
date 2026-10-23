package com.jaeychoi.omnime.domain.notice;

import java.util.List;
import java.util.Map;

/** 마크다운 본문을 덩어리로 나눈다. 크기를 모르는 사진은 덩어리를 만들지 않는다. */
public interface NoticeBodyReader {

    /** @param imageSizes 사진 주소 → 크기. 본문에 적힌 주소 그대로가 열쇠다. */
    List<NoticeBlock> read(String markdown, Map<String, NoticeImageSize> imageSizes);
}
