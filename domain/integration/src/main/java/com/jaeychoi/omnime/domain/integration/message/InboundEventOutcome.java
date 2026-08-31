package com.jaeychoi.omnime.domain.integration.message;

import java.util.Optional;

/**
 * 이벤트 하나를 처리한 결과.
 *
 * <p>버린 것의 수를 함께 돌려준다. 고르지 않은 방과 이미 받은 메시지는 조용히 버리는 것이 맞지만,
 * 아무 흔적도 남기지 않으면 "왜 메시지가 안 들어오지"에 답할 방법이 없다. 무엇을 버렸는지가 아니라
 * 몇 개를 버렸는지만 남긴다 — 본문도 방 id도 로그에 남길 값이 아니다.
 *
 * <p>{@code discarded}를 {@code ignored}와 나누는 이유는 물음이 다르기 때문이다. 무시는 우리가 볼
 * 이유가 없던 것이고, 걸러 냄은 <b>판정기가 내린 결정</b>이다. 섞어 두면 관문이 너무 세게 잡고 있는
 * 것을 알아챌 방법이 없다.
 */
public record InboundEventOutcome(String challenge, int stored, int discarded, int ignored) {

    static InboundEventOutcome handshake(String challenge) {
        return new InboundEventOutcome(challenge, 0, 0, 0);
    }

    static InboundEventOutcome received(int stored, int discarded, int ignored) {
        return new InboundEventOutcome(null, stored, discarded, ignored);
    }

    /** 값이 있으면 제공자에게 그대로 되돌려 줄 본문이고, 저장된 메시지는 없다. */
    public Optional<String> handshakeChallenge() {
        return Optional.ofNullable(challenge);
    }
}
