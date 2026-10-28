package com.jaeychoi.omnime.infrastructure.redis;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEvent;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventType;

/**
 * 사건이 Redis를 지나갈 때의 모양. 도메인 record를 그대로 직렬화하지 않는 이유는 열거형의 자바
 * 이름이 아니라 <b>계약으로 정한 이름</b>({@code interpretation.completed})이 나가야 하기 때문이다.
 *
 * <p>본문은 싣지 않는다. {@code label}은 에이전트 진행 문구로, 서버가 정해 둔 글이다. 사용자의 일정 내용이 메시지 버스를 지나가지 않고, 받는 쪽은 언제나 자기
 * 권한으로 다시 조회한다.
 */
record InterpretationEventPayload(String type, String userId, String jobId, String interpretationId, String label) {

    static InterpretationEventPayload from(InterpretationEvent event) {
        return new InterpretationEventPayload(
                event.type().wireName(),
                event.userId().toString(),
                event.jobId() == null ? null : event.jobId().toString(),
                event.interpretationId() == null
                        ? null
                        : event.interpretationId().toString(),
                event.label());
    }

    InterpretationEvent toDomain() {
        return new InterpretationEvent(
                InterpretationEventType.ofWireName(type),
                UUID.fromString(userId),
                toUuid(jobId),
                toUuid(interpretationId),
                label);
    }

    private static UUID toUuid(String value) {
        return value == null ? null : UUID.fromString(value);
    }
}
