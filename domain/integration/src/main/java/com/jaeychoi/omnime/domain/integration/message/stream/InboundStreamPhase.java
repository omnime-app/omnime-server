package com.jaeychoi.omnime.domain.integration.message.stream;

/** 상시 연결의 지금 단계. */
public enum InboundStreamPhase {
    /** 꺼져 있거나 자격 증명이 없어 붙지 않는다(의도된 상태). */
    IDLE,
    CONNECTING,
    /** 세션이 READY·RESUMED까지 왔다. 메시지가 들어올 수 있는 상태. */
    CONNECTED,
    /** 끊겨 다시 붙으려는 중. */
    RECONNECTING,
    /** 다시 붙어도 같은 답인 끊김(토큰·intent). 사람이 설정을 고치고 서버를 다시 띄워야 한다. */
    ABANDONED,
    STOPPED
}
