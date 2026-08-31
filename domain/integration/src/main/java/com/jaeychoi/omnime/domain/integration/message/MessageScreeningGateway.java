package com.jaeychoi.omnime.domain.integration.message;

import java.util.UUID;

/**
 * 저장한 메시지를 선별 대기열에 싣는 자리.
 *
 * <p><b>저장이 먼저이고 싣는 것이 그다음이다.</b> 순서를 뒤집으면 워커가 아직 존재하지 않는 메시지를
 * 꺼낸다. 반대로 저장 뒤 싣기가 실패하면 {@code PENDING}으로 남고 복구 스윕이 다시 싣는다.
 */
public interface MessageScreeningGateway {

    void submit(UUID receivedMessageId);
}
