package com.jaeychoi.omnime.domain.notice;

/**
 * Spring Data의 {@code Pageable}을 대신하는 도메인 전용 페이지 요청.
 *
 * <p>상한(예: size 최대 100)은 HTTP 경계(컨트롤러의 Jakarta 검증)에서 막는다. 여기서는 값 자체가
 * 의미를 가질 수 있는 최소한만 검증한다.
 */
public record PageRequest(int page, int size) {

    public PageRequest {
        if (page < 0) {
            throw new IllegalArgumentException("page must not be negative");
        }
        if (size < 1) {
            throw new IllegalArgumentException("size must be at least 1");
        }
    }
}
