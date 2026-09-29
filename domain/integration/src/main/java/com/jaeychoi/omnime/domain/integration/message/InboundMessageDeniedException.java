package com.jaeychoi.omnime.domain.integration.message;

/**
 * 이 연동의 토큰으로는 메시지 본문을 읽을 수 없다고 제공자가 답했다(인증·권한 거절). 본문을 따로 불러야
 * 하는 제공자에게만 일어난다.
 *
 * <p><b>메시지가 없다는 말이 아니라 이 사람이 읽을 수 없다는 말이다.</b> 그래서 수신 경로는 여기서
 * 포기하지 않고 같은 방을 고른 다음 사람의 토큰으로 다시 부른다. 그리고 거절당한 사람에게는 그 메시지를
 * 나눠 주지 않는다 — 제공자가 읽을 수 없다고 한 사람에게 남의 토큰으로 가져온 본문을 건네면 안 된다.
 *
 * <p>일시적 실패(5xx)나 지워진 메시지는 여기 오지 않는다. 그것은 누구의 토큰으로 불러도 답이 같으므로
 * 다음 사람에게 넘기면 제공자 호출만 사람 수만큼 늘어난다.
 */
public class InboundMessageDeniedException extends InboundMessageUnavailableException {

    public InboundMessageDeniedException(String message, Throwable cause) {
        super(message, cause);
    }
}
