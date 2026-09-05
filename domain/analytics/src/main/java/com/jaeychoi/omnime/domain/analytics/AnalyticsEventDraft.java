package com.jaeychoi.omnime.domain.analytics;

import java.time.Instant;
import java.util.UUID;

/**
 * 클라이언트가 보내온 이벤트 한 건, 아직 다듬어지기 전.
 *
 * <p>{@link AnalyticsEvent}와 나눠 둔 이유는 신뢰 수준이 다르기 때문이다. 이것은 네트워크에서 온
 * 값이라 무엇이든 들어 있을 수 있고, {@code AnalyticsEvent}는 도메인이 자르고 채운 뒤의 것이다.
 * 둘을 한 타입으로 두면 "이 값이 검증된 것인지"를 쓰는 자리마다 다시 물어야 한다.
 */
public record AnalyticsEventDraft(
        UUID clientEventId,
        String name,
        Instant occurredAt,
        String anonymousId,
        UUID sessionId,
        AnalyticsProps props,
        ClientContext client) {}
