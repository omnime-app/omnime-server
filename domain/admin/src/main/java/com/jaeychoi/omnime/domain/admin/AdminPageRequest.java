package com.jaeychoi.omnime.domain.admin;

import com.jaeychoi.omnime.support.common.PageRequest;

/**
 * 운영 콘솔 목록의 페이지 요청 — 기본 20개, 상한 50개. 화면이 더 큰 값을 보내도 상한까지만 준다(대량 열람을 구조적으로 막는 자리, 회원
 * 목록과 같다). 0 이하는 틀린 요청이라 400이다.
 */
public record AdminPageRequest(int page, Integer size) {

    public static final int MAX_PAGE_SIZE = 50;
    private static final int DEFAULT_PAGE_SIZE = 20;

    public PageRequest toPageRequest() {
        if (size != null && size < 1) {
            throw new PageRequest.InvalidPageRequestException("size must be at least 1: " + size);
        }
        return new PageRequest(page, size == null ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE));
    }
}
