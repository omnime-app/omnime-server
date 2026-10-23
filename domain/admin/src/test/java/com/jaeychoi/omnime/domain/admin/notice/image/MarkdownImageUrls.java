package com.jaeychoi.omnime.domain.admin.notice.image;

import java.util.List;
import java.util.regex.Pattern;

/** 시험용 사진 주소 찾기. 실제 것은 마크다운을 읽어서 찾지만, 여기서는 {@code ![설명](주소)}만 보면 된다. */
public final class MarkdownImageUrls implements NoticeImageReferences {

    private static final Pattern IMAGE = Pattern.compile("!\\[[^\\]]*]\\(([^)\\s]+)\\)");

    @Override
    public List<String> imageUrlsIn(String markdown) {
        return IMAGE.matcher(markdown)
                .results()
                .map(match -> match.group(1))
                .distinct()
                .toList();
    }
}
