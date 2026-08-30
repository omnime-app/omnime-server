package com.jaeychoi.omnime.domain.integration.message;

/**
 * 본문까지 확보한 메시지. {@link InboundEventGateway#materialize}가 만든다.
 *
 * <p>여기까지 오면 제공자 사이의 차이는 이미 사라져 있다. 본문을 이벤트에서 그대로 꺼냈는지 제공자
 * API를 한 번 더 불러 가져왔는지는 도메인이 알 필요가 없다.
 */
public record InboundMessage(InboundMessageRef ref, String text) {}
