package com.jaeychoi.omnime.domain.integration.message.membership;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 제공자가 구성원인지 아닌지 답하지 못했다 — 토큰 거절, 제공자 장애, 시간 초과, 설정 누락.
 *
 * <p>"아니다"와 다르다. 아니라는 답은 기억해 두지만 이 실패는 기억하지 않는다 — 제공자가 잠깐 흔들린 것을
 * 10분 동안 "구성원이 아니다"로 굳히면 그사이 그 사람 몫이 전부 빠진다. 그래도 이번 메시지는 그 사람에게
 * 주지 않는다(닫힌 쪽으로 실패한다).
 */
public class RoomMembershipUnavailableException extends DomainException {

    public RoomMembershipUnavailableException(String message) {
        super(message);
    }

    public RoomMembershipUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
