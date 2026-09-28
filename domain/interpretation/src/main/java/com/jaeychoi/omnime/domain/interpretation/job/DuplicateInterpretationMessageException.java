package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 앱이 붙인 id의 말이 이미 있어 저장하지 못했다. <b>미리 보는 검사가 아니라 유니크 인덱스가 잡은 것</b>이라, 같은 말을 동시에
 * 보낸 둘 중 진 쪽이 여기로 온다. 부르는 쪽은 트랜잭션이 되돌려진 뒤 먼저 들어간 요청을 찾아 그것을 돌려준다 — 사용자에게는
 * 오류가 아니라 같은 요청이다.
 */
public class DuplicateInterpretationMessageException extends DomainException {

    public DuplicateInterpretationMessageException(UUID clientMessageId, Throwable cause) {
        super("Interpretation message " + clientMessageId + " has already been received", cause);
    }
}
