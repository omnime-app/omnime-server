package com.jaeychoi.omnime.domain.integration.message;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 웹훅 요청이 제공자가 보낸 것임을 확인하지 못했다. 서명 불일치, 서명 헤더 누락, 리플레이 창을 벗어난
 * 타임스탬프가 모두 여기로 온다.
 *
 * <p>무엇이 어긋났는지는 응답에 싣지 않는다. 이 엔드포인트는 인증 없이 열려 있어 아무나 두드릴 수
 * 있고, 실패 사유를 되돌려 주면 서명을 맞춰 보는 실마리가 된다.
 */
public class InboundEventVerificationFailedException extends DomainException {

    public InboundEventVerificationFailedException(String message) {
        super(message);
    }

    public InboundEventVerificationFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
