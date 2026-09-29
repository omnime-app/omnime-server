package com.jaeychoi.omnime.domain.integration.message;

import java.time.Instant;
import java.util.UUID;

/**
 * 관문을 통과해 받는 사람 몫으로 저장까지 끝난 메시지 하나. 해석으로 넘기는 데 필요한 것만 들어 있다.
 *
 * <p>{@code occurredAt}은 방에 올라온 시각이다 — 말 속 "내일"을 이 시각으로 푼다. {@code speaker}는 방 묶음 안의 가명(A, B, C …)이고
 * 묶지 않는 글(네이버 밴드)에는 없다.
 */
public record AcceptedMessage(UUID messageId, String text, Instant occurredAt, String speaker) {}
