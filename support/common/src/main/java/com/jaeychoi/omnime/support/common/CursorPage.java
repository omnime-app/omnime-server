package com.jaeychoi.omnime.support.common;

import java.util.List;
import java.util.Optional;

/**
 * 커서 기반 페이징 응답. 도메인을 가리지 않는 그릇이라 {@code support:common}에 산다 — 일정 목록과 AI
 * 요청 기록이 같은 모양을 쓰고, 도메인 모듈끼리는 서로 의존하지 않기 때문이다.
 *
 * <p>{@code totalElements}는 조건에 맞는 전체 개수이고 대부분의 페이지에서 비어 있다. 무한 스크롤은
 * 총 개수를 필요로 하지 않으며, 세는 데 목록 쿼리와 별개의 조회가 한 번 더 든다. 채우는 곳은 검색의
 * 첫 페이지 하나뿐이고 나머지는 비워 둔다.
 */
public record CursorPage<T>(List<T> content, String nextCursor, boolean hasNext, Optional<Long> totalElements) {

    public CursorPage {
        content = List.copyOf(content);
    }

    /** 총 개수를 세지 않은 페이지. */
    public CursorPage(List<T> content, String nextCursor, boolean hasNext) {
        this(content, nextCursor, hasNext, Optional.empty());
    }
}
