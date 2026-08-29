package com.jaeychoi.omnime.domain.notice;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * Spring Data의 {@code Pageable}을 대신하는 도메인 전용 페이지 요청.
 *
 * <p>상한을 HTTP 경계가 아니라 여기서 막는다. 컨트롤러에 Jakarta 파라미터 제약을 붙이려면
 * {@code @Validated}가 필요한데, 그러면 ApiSpec 인터페이스를 구현하는 메서드가 파라미터 제약을
 * 재정의하는 꼴이 되어 Bean Validation이 거부한다(HV000151). 상한은 원래 도메인 규칙이기도 하다.
 */
public record PageRequest(int page, int size) {

    public static final int MAX_SIZE = 100;

    public PageRequest {
        if (page < 0) {
            throw new InvalidPageRequestException("page must not be negative: " + page);
        }
        if (size < 1) {
            throw new InvalidPageRequestException("size must be at least 1: " + size);
        }
        if (size > MAX_SIZE) {
            throw new InvalidPageRequestException("size must not exceed " + MAX_SIZE + ": " + size);
        }
    }

    /** 페이지 요청이 규칙을 벗어났다. HTTP 400으로 매핑된다. */
    public static class InvalidPageRequestException extends DomainException {

        public InvalidPageRequestException(String message) {
            super(message);
        }
    }
}
