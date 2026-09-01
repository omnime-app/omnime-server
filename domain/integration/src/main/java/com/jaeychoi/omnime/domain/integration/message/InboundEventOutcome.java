package com.jaeychoi.omnime.domain.integration.message;

import java.util.Optional;

/**
 * 이벤트 하나를 처리한 결과.
 *
 * <p>버린 것의 수를 함께 돌려준다. 고르지 않은 방과 본문을 얻지 못한 메시지는 조용히 버리는 것이
 * 맞지만, 아무 흔적도 남기지 않으면 "왜 메시지가 안 들어오지"에 답할 방법이 없다. 무엇을 버렸는지가
 * 아니라 몇 개를 버렸는지만 남긴다 — 본문도 방 id도 로그에 남길 값이 아니다.
 *
 * <p>센 것이 저장이 아니라 <b>싣기</b>다. 판정과 저장이 워커로 넘어가면서 이 경로가 아는 것은
 * 대기열에 실은 수까지이고, 그중 몇이 실제로 남았는지는 여기서 알 수 없다.
 */
public record InboundEventOutcome(String challenge, int queued, int ignored) {

    static InboundEventOutcome handshake(String challenge) {
        return new InboundEventOutcome(challenge, 0, 0);
    }

    static InboundEventOutcome received(int queued, int ignored) {
        return new InboundEventOutcome(null, queued, ignored);
    }

    /** 값이 있으면 제공자에게 그대로 되돌려 줄 본문이고, 실린 메시지는 없다. */
    public Optional<String> handshakeChallenge() {
        return Optional.ofNullable(challenge);
    }
}
