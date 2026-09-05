package com.jaeychoi.omnime.domain.analytics;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 사용자가 한 행동 한 건.
 *
 * <p>{@code clientEventId}가 멱등키다. 클라이언트는 유실보다 중복을 택했다 — 보내다 실패하면 같은
 * 배치를 되돌려 다시 보내므로 같은 이벤트가 두 번 이상 도착한다. 접는 자리는 서버이고 기준은 이 값이다.
 *
 * <p>{@code id}는 v7이다. 이 표는 append-only로 가장 빠르게 자라는 표라 무작위 v4를 쓰면 B-tree가
 * 사방에서 갈라진다.
 *
 * <p><b>{@code occurredAt}은 기기 시각이고 신뢰할 수 없다.</b> 시계가 틀린 기기가 2099년을 보내면 그
 * 이벤트는 어떤 기간 집계에도 잡히지 않는다. 그래서 {@link #received}가 미래를 서버 시각으로 되돌린다 —
 * 버리지 않는 이유는 그 행동이 실제로 일어났기 때문이다. 원래 시각을 되살릴 필요는 없다. 무엇이
 * 언제 눌렸는지를 세는 것이 이 표의 전부이고, 도착 시각은 어차피 따로 남는다.
 */
public record AnalyticsEvent(
        UUID id,
        UUID clientEventId,
        UUID userId,
        String name,
        Instant occurredAt,
        String anonymousId,
        UUID sessionId,
        AnalyticsProps props,
        ClientContext client) {

    /** 이름의 상한. 클라이언트가 상수로 만드는 값이라 이보다 길면 이름이 아니라 내용이다. */
    public static final int MAX_NAME_LENGTH = 100;

    public static final int MAX_ANONYMOUS_ID_LENGTH = 100;

    /**
     * 기기 시각이 이만큼 앞서 있으면 시계가 틀린 것으로 본다. 시간대를 잘못 더한 기기가 하루 안쪽으로
     * 어긋나는 일은 흔하므로, 그 폭까지는 기기 말을 믿는다.
     */
    private static final java.time.Duration CLOCK_SKEW_TOLERANCE = java.time.Duration.ofDays(1);

    public static AnalyticsEvent received(
            UUID clientEventId,
            UUID userId,
            String name,
            Instant occurredAt,
            String anonymousId,
            UUID sessionId,
            AnalyticsProps props,
            ClientContext client,
            Instant now) {
        Instant when = occurredAt.isAfter(now.plus(CLOCK_SKEW_TOLERANCE)) ? now : occurredAt;
        return new AnalyticsEvent(
                UuidV7.generate(),
                clientEventId,
                userId,
                clip(name, MAX_NAME_LENGTH),
                when,
                clip(anonymousId, MAX_ANONYMOUS_ID_LENGTH),
                sessionId,
                props == null ? AnalyticsProps.empty() : props,
                client == null ? new ClientContext(null, null, null, null) : client);
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
