package com.jaeychoi.omnime.domain.integration.room;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 제공자가 방 목록을 주지 못했다. 토큰 문제가 아니라 제공자 사정이므로 연동 상태를 건드리지 않는다 —
 * 잠깐 흔들린 것뿐인데 멀쩡한 연동을 재동의로 떨어뜨리면 사용자가 이유 없이 다시 로그인해야 한다.
 */
public class IntegrationRoomsUnavailableException extends DomainException {

    public IntegrationRoomsUnavailableException(String message) {
        super(message);
    }

    public IntegrationRoomsUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
