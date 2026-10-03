package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.team.invite.InviteCodeAttempts;

/**
 * 틀린 초대 코드 수를 사용자마다 고정 창으로 센다. 키 하나에 수 하나, 창의 첫 시도가 수명을 건다 — 창이 끝나면 키가 사라져
 * 다시 0부터다. 청소 코드가 없다.
 *
 * <p><b>{@code INCR}은 원자적이다.</b> 같은 사람이 여러 기기에서 한꺼번에 넣어도 수가 빠지지 않는다. 수명은 처음 센 때(값이 1)만
 * 건다 — 셀 때마다 다시 걸면 꾸준히 틀리는 사람의 창이 끝나지 않는다. 처음 센 뒤 수명을 걸기 전에 죽으면 수명 없는 키가
 * 남으므로, 수명이 없는 키를 보면 그때 건다.
 */
final class RedisInviteCodeAttempts implements InviteCodeAttempts {

    private static final String KEY_PREFIX = "omnime:team:invite-code-failures:";

    private final StringRedisTemplate redis;
    private final int maxFailures;
    private final Duration window;

    RedisInviteCodeAttempts(StringRedisTemplate redis, int maxFailures, Duration window) {
        if (maxFailures < 1 || window == null || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("invite code attempts need a positive limit and window");
        }
        this.redis = redis;
        this.maxFailures = maxFailures;
        this.window = window;
    }

    @Override
    public boolean exhausted(UUID userId) {
        String count = redis.opsForValue().get(redisKey(userId));
        return count != null && Long.parseLong(count) >= maxFailures;
    }

    @Override
    public void recordFailure(UUID userId) {
        String key = redisKey(userId);
        Long count = redis.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redis.expire(key, window);
            return;
        }
        Long ttl = redis.getExpire(key);
        if (ttl != null && ttl < 0) {
            redis.expire(key, window);
        }
    }

    static String redisKey(UUID userId) {
        return KEY_PREFIX + userId;
    }
}
