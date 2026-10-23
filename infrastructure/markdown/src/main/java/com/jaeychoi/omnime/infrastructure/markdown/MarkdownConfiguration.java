package com.jaeychoi.omnime.infrastructure.markdown;

import org.commonmark.parser.Parser;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageReferences;
import com.jaeychoi.omnime.domain.notice.NoticeBodyReader;

/** 읽는 쪽(앱에 줄 덩어리)과 검사하는 쪽(본문 속 사진)이 같은 파서를 쓴다. 둘이 다르게 읽으면 검사를 통과한 사진이 앱에 안 보인다. */
@Configuration
public class MarkdownConfiguration {

    private final Parser parser = Parser.builder().build();

    @Bean
    NoticeBodyReader noticeBodyReader() {
        return new CommonmarkNoticeBodyReader(parser);
    }

    @Bean
    NoticeImageReferences noticeImageReferences() {
        return new CommonmarkNoticeImageReferences(parser);
    }
}
