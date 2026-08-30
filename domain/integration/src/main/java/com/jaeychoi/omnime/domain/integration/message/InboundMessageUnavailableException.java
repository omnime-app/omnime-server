package com.jaeychoi.omnime.domain.integration.message;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 이벤트가 가리키는 메시지의 본문을 가져오지 못했다. 이벤트에 본문이 실려 오지 않아 제공자에게 다시
 * 물어야 하는 제공자에게만 일어난다.
 *
 * <p>이 실패는 <b>이벤트 전체가 아니라 그 메시지 하나만</b> 버린다. 요청을 실패시키면 제공자가 그것을
 * 전달 실패로 세는데, Webex는 5분 안에 100번 실패한 웹훅을 꺼 버리고 자동으로 되살리지 않는다. 메시지
 * 하나를 살리려다 그 방의 수신 전체를 잃는 것은 남는 장사가 아니다.
 *
 * <p>지워진 메시지처럼 다시 물어도 답이 같은 실패와, 제공자가 잠깐 흔들린 실패를 여기서 나누지 않는다.
 * 재시도할 곳이 없기 때문이다 — 큐도 배치도 없는 지금 두 경우의 결말은 "이 메시지의 본문은 없다"로
 * 같고, 몇 개가 그렇게 버려졌는지는 {@link InboundEventOutcome#ignored()}가 말해 준다.
 */
public class InboundMessageUnavailableException extends DomainException {

    public InboundMessageUnavailableException(String message) {
        super(message);
    }

    public InboundMessageUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
