package com.jaeychoi.omnime.infrastructure.markdown;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Image;
import org.commonmark.parser.Parser;

import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageReferences;

/**
 * 본문 어디에 있든 사진이면 센다 — 목록 안의 사진처럼 앱이 그리지 않는 자리라도. 그리지 않는다고 세지 않으면 40장 상한과 "우리 사진만"
 * 검사를 그 자리로 비켜 갈 수 있다.
 */
final class CommonmarkNoticeImageReferences implements NoticeImageReferences {

    private final Parser parser;

    CommonmarkNoticeImageReferences(Parser parser) {
        this.parser = parser;
    }

    @Override
    public List<String> imageUrlsIn(String markdown) {
        Set<String> urls = new LinkedHashSet<>();
        parser.parse(markdown == null ? "" : markdown).accept(new AbstractVisitor() {
            @Override
            public void visit(Image image) {
                urls.add(image.getDestination());
                visitChildren(image);
            }
        });
        return new ArrayList<>(urls);
    }
}
