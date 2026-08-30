package com.jaeychoi.omnime.domain.integration.message;

import java.util.UUID;

/**
 * 저장한 메시지를 AI 해석 대기열로 넘기는 자리.
 *
 * <p>해석은 {@code domain:interpretation}에 있고 이 모듈은 그것을 알지 못한다. 엮는 일은
 * {@code app:api}가 한다.
 *
 * <p>여기서 해석이 <b>일어나지 않는다.</b> 넘기는 것까지가 수신 경로의 일이고, 실제 해석은 워커가
 * 뒤에서 한다 — 그래야 응답이 Slack의 3초 제한 안에 끝난다.
 */
public interface MessageInterpretationGateway {

    void enqueue(UUID userId, String providerKey, ReceivedMessage message);
}
