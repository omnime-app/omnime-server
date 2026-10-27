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
public record InterpretationEvent(
        InterpretationEventType type, UUID userId, UUID jobId, UUID interpretationId, String label) {

    public InterpretationEvent(InterpretationEventType type, UUID userId, UUID jobId, UUID interpretationId) {
        this(type, userId, jobId, interpretationId, null);
    }

    /**
     * 에이전트가 도구를 쓰기 시작했다. {@code label}은 도구가 정해 둔 진행 문구("다음 주 저녁 보는 중")라 사용자 데이터가 아니다 —
     * 본문을 싣지 않는 규칙 그대로다.
     */
    public static InterpretationEvent progress(UUID userId, UUID jobId, String label) {
        return new InterpretationEvent(InterpretationEventType.AGENT_PROGRESS, userId, jobId, null, label);
    }
}
