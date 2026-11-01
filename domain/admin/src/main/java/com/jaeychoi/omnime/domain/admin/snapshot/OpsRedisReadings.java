package com.jaeychoi.omnime.domain.admin.snapshot;

import java.time.Instant;

/**
 * 상태판의 Redis 쪽 값을 읽는다. <b>싼 명령만</b> 쓴다 — {@code LLEN}·{@code ZCARD}·{@code ZCOUNT}·{@code PUBSUB NUMSUB}·{@code PTTL}.
 * {@code KEYS}·{@code SCAN}·{@code SMEMBERS}·{@code HGETALL}·{@code LRANGE 0 -1}·{@code XRANGE} 통째는 쓰지 않는다(시험이 막는다). 키 하나에
 * 하나인 것(중복 막기 {@code seen:*}·세션)은 세는 길이 순회뿐이라 세지 않는다.
 */
public interface OpsRedisReadings {

    OpsSnapshot.RedisReadings read(Instant now);
}
