package com.jaeychoi.omnime.domain.schedule.model;

import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

/**
 * 커서 기반 페이징 응답.
 *
 * <p>{@code totalElements}는 조건에 맞는 전체 개수이고 대부분의 페이지에서 비어 있다. 무한 스크롤은
 * 총 개수를 필요로 하지 않으며, 세는 데 목록 쿼리와 별개의 조회가 한 번 더 든다. 채우는 곳은
 * {@link ScheduleRepository#search} — 검색의 첫 페이지 — 하나뿐이다. 목록 조회
 * ({@link ScheduleRepository#findFromAnchor}, {@link ScheduleRepository#findAfterCursor})과 검색의
 * 두 번째 이후 페이지({@link ScheduleRepository#searchAfterCursor})는 비워 둔다.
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
