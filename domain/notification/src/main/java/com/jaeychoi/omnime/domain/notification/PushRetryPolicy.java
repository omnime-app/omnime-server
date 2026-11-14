package com.jaeychoi.omnime.domain.notification;

import java.time.Duration;
import java.time.Instant;

/**
 * 못 보낸 알림을 언제까지, 몇 번, 얼마 간격으로 다시 보낼지.
 *
 * <p><b>일정 알림은 누락이 중복보다 나쁘다</b>(사용자 결정 2026-11-14). 그래서 보내다 실패하면 기록을 지우거나 그대로 두지 않고 다음 시도
 * 시각을 적어 둔다. 다시 보내 생기는 중복은 같은 알림 표식({@link NotificationKey#collapseId})으로 기기에서 덮는다.
 *
 * <p><b>맡음({@code lease})</b>은 보내는 동안 다른 서버가 같은 줄을 가져가지 못하게 미뤄 두는 시간이다. 보내던 서버가 죽어 결과를 적지
 * 못하면 이 시간이 지나 다른 서버가 다시 보낸다 — 그래서 한 번의 발송(기기 수 × 연결 5초 + 응답 10초)보다 넉넉해야 한다. 짧으면 아직
 * 보내는 중인 것을 다른 서버가 또 보낸다.
 *
 * @param maxAttempts 처음 보내기를 포함한 최대 시도 수. 넘으면 실패로 닫는다
 * @param lease 한 번 보내는 동안 다른 서버가 가져가지 못하게 미뤄 두는 시간
 * @param firstBackoff 첫 실패 뒤 기다리는 시간. 실패할 때마다 두 배
 * @param maxBackoff 기다리는 시간의 상한
 */
public record PushRetryPolicy(int maxAttempts, Duration lease, Duration firstBackoff, Duration maxBackoff) {

    /** 30초→1분→2분→4분→8분, 여섯 번이면 처음부터 약 16분 동안 시도한다. */
    public static final PushRetryPolicy DEFAULT =
            new PushRetryPolicy(6, Duration.ofMinutes(2), Duration.ofSeconds(30), Duration.ofMinutes(10));

    /** 일정 미리 알림은 몇 분 앞에 울린다 — 10분 넘게 늦은 "10분 전"은 이미 시작한 일정이다. */
    static final Duration EVENT_REMINDER_TTL = Duration.ofMinutes(10);

    /** 나머지 소식은 한 시간 안이면 늦게라도 받을 가치가 있다. 시도 수 상한(약 16분)이 먼저 닿는다. */
    static final Duration DEFAULT_TTL = Duration.ofHours(1);

    public PushRetryPolicy {
        if (maxAttempts < 1
                || lease == null
                || firstBackoff == null
                || maxBackoff == null
                || lease.isNegative()
                || lease.isZero()
                || firstBackoff.isNegative()
                || maxBackoff.compareTo(firstBackoff) < 0) {
            throw new IllegalArgumentException("Invalid push retry policy");
        }
    }

    /**
     * 이 갈래의 알림을 언제까지 보낼 가치가 있는지. 지나면 다시 보내지 않는다 — "내일 마감돼요"가 마감 뒤에 오면 틀린 말이 된다.
     *
     * <p><b>광고성 알림은 다시 보내지 않는다</b>(지금처럼 한 번만). 같은 광고가 두 번 뜨는 것이 한 번 빠지는 것보다 나쁘고, 빠진 광고에
     * 사용자가 잃는 것은 없다. 처음 보내는 순간을 만료로 두어 다시 보내는 작업이 고르지 않게 한다.
     */
    public Instant expiresAt(NotificationCategory category, Instant now) {
        return switch (category) {
            case MARKETING -> now;
            case EVENT_REMINDER -> now.plus(EVENT_REMINDER_TTL);
            default -> now.plus(DEFAULT_TTL);
        };
    }

    /** {@code attempt}번째 시도가 실패한 뒤 기다리는 시간. 시도할 때마다 두 배, 상한에서 멈춘다. */
    public Duration backoffAfter(int attempt) {
        Duration wait = firstBackoff;
        for (int tried = 1; tried < attempt && wait.compareTo(maxBackoff) < 0; tried++) {
            wait = wait.multipliedBy(2);
        }
        return wait.compareTo(maxBackoff) > 0 ? maxBackoff : wait;
    }

    /** 이 시도가 마지막이었는가. */
    public boolean exhaustedAfter(int attempt) {
        return attempt >= maxAttempts;
    }
}
