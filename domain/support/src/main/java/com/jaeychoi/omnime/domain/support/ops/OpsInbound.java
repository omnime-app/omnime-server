package com.jaeychoi.omnime.domain.support.ops;

import java.util.Optional;

import com.jaeychoi.omnime.domain.support.CaseDecision;

/**
 * 운영 채널에서 들어온 요청 하나를 서명 확인하고 해석한 것. 어댑터가 만든다 — 서명이 서지 않은 요청은 여기까지 오지 않는다.
 *
 * @see OpsInteractionGateway
 */
public sealed interface OpsInbound {

    /** 채널이 주소를 확인하려고 부른 것. */
    record Ping() implements OpsInbound {}

    /**
     * 버튼을 눌렀거나 창을 제출했다.
     *
     * @param replyRef 이 요청에 뒤늦게 답할 자리(누른 사람에게만 보이는 한 줄). 잠깐만 쓸 수 있고 저장하지 않는다
     * @param text 창에 쓴 글
     */
    record Pressed(ButtonIds.Pressed button, String channelUserRef, String replyRef, Optional<String> text)
            implements OpsInbound {
        public CaseDecision decision() {
            return button.decision();
        }
    }

    /**
     * 서버 에러 알림의 [조사]를 눌렀다.
     *
     * @param messageRef 그 알림 메시지의 자리 — 조사 결과를 그 아래 스레드에 단다
     */
    record AlertPressed(ButtonIds.AlertButton alert, String channelUserRef, String replyRef, String messageRef)
            implements OpsInbound {}

    /** 이 서버가 다루지 않는 요청이다. */
    record Unknown() implements OpsInbound {}
}
