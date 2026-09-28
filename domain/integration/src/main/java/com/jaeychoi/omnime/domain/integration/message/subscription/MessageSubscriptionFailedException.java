package com.jaeychoi.omnime.domain.integration.message.subscription;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 제공자에게 구독을 걸거나 풀지 못했다.
 *
 * <p>이 실패는 사용자의 방 선택을 막지 않는다. 선택은 사용자가 우리에게 밝힌 의도이고 구독은 그것을
 * 제공자 쪽에 반영한 부수 효과라, 제공자가 흔들렸다는 이유로 의도를 되돌리면 사용자는 자기가 고른
 * 것과 다른 화면을 보게 된다. 특히 선택을 <b>푸는</b> 요청까지 막히면 수집을 멈출 방법이 사라진다.
 */
public class MessageSubscriptionFailedException extends DomainException {

    public MessageSubscriptionFailedException(String message) {
        super(message);
    }

    public MessageSubscriptionFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
