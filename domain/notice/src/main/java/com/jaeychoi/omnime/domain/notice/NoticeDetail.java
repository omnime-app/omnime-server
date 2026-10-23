package com.jaeychoi.omnime.domain.notice;

import java.util.List;

/** 상세 화면이 받는 공지. 원문({@link Notice#content()})과 그것을 나눈 덩어리를 함께 든다. */
public record NoticeDetail(Notice notice, List<NoticeBlock> blocks) {
    public NoticeDetail {
        blocks = List.copyOf(blocks);
    }
}
