package com.jaeychoi.omnime.domain.integration.message.stream;

/**
 * 메시지를 웹훅이 아니라 상시 연결로 받는 연동 하나의 연결 상태. 운영 상태판이 30초마다 읽어 워커 표에 덮어쓴다 — 연결이 직접 표에 쓰지 않는 이유는
 * 연결 쪽 스레드가 DB를 기다리지 않게 하려는 것이다.
 */
public interface InboundStreamStatus {

    /** 어느 연동의 연결인가({@code discord} 같은 제공자 키). */
    String providerKey();

    /** 지금 상태. 메모리에 든 값을 그대로 읽는다 — 부르는 비용이 없다. */
    InboundStreamState current();
}
