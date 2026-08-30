package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.UUID;

/**
 * 사용자 한 명에게 전할 사건 하나.
 *
 * <p>본문을 싣지 않는다 — 사용자의 일정 내용이 메시지 버스를 지나가지 않게 하고, 받은 쪽이 언제나
 * 자기 권한으로 다시 조회하게 한다.
 *
 * <p>{@code jobId}는 메신저에서 온 해석이면 앱이 모르는 값이다. 그래서 스트림은 잡별이 아니라
 * <b>사용자 단위</b>다.
 */
public record InterpretationEvent(InterpretationEventType type, UUID userId, UUID jobId, UUID interpretationId) {}
