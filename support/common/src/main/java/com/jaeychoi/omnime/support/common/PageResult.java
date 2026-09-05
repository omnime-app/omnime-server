package com.jaeychoi.omnime.support.common;

import java.util.List;

/** Spring Data의 {@code Page}를 대신하는 도메인 전용 페이지 응답. */
public record PageResult<T>(List<T> content, int page, int size, long totalElements) {

    public PageResult {
        content = List.copyOf(content);
    }
}
