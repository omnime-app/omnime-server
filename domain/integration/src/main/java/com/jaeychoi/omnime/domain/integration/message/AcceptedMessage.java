package com.jaeychoi.omnime.domain.integration.message;

import java.util.UUID;

/**
 * 관문을 통과해 저장까지 끝난 메시지. 해석으로 넘기는 데 필요한 것만 들어 있다 — 워커가 저장 뒤에
 * 연동을 다시 읽지 않아도 되도록.
 */
public record AcceptedMessage(UUID messageId, UUID userId, String providerKey, String text) {}
