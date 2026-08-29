package com.jaeychoi.omnime.domain.schedule;

import java.util.List;

/** 커서 기반 페이징 응답. 총 개수를 세지 않는다({@code totalElements} 없음) — 무한 스크롤에는 필요 없다. */
public record CursorPage<T>(List<T> content, String nextCursor, boolean hasNext) {

    public CursorPage {
        content = List.copyOf(content);
    }
}
