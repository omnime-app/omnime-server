package com.jaeychoi.omnime.infrastructure.markdown;

import static org.assertj.core.api.Assertions.assertThat;

import org.commonmark.parser.Parser;
import org.junit.jupiter.api.Test;

class CommonmarkNoticeImageReferencesTest {

    private final CommonmarkNoticeImageReferences references =
            new CommonmarkNoticeImageReferences(Parser.builder().build());

    /** 앱이 그리지 않는 자리(목록 안)의 사진도 센다. 세지 않으면 상한과 "우리 사진만" 검사를 그 자리로 비켜 간다. */
    @Test
    void findsImagesAnywhereInOrderOnce() {
        String markdown =
                "![](https://a/1.jpg)\n\n- ![](https://a/2.jpg)\n\n## ![](https://a/3.jpg)\n\n![](https://a/1.jpg)";

        assertThat(references.imageUrlsIn(markdown))
                .containsExactly("https://a/1.jpg", "https://a/2.jpg", "https://a/3.jpg");
    }

    @Test
    void plainTextHasNone() {
        assertThat(references.imageUrlsIn("그냥 글\n둘째 줄")).isEmpty();
    }
}
