package com.jaeychoi.omnime.domain.integration.poll;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 이번에는 방의 글을 읽지 못했다. 토큰 문제가 아니므로 연동 상태를 건드리지 않고, 그 방의 다음 차례만
 * 뒤로 민다.
 */
public class RoomPostsUnavailableException extends DomainException {

    public RoomPostsUnavailableException(String message) {
        super(message);
    }

    public RoomPostsUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
