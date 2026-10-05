package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectLock;

/**
 * 연동 해제 작업 한 회차를 한 대만 돌게 한다. {@link RedisWithdrawnUserCleanupLock}과 같은 방식이다 — {@code SET NX PX}로 잡고,
 * 놓을 때는 표식을 맞춰 본 뒤 지운다.
 */
final class RedisIntegrationDisconnectLock implements IntegrationDisconnectLock {

    static final String KEY = "integration-disconnect";

    /** 내 표식일 때만 지운다. 맞대 보는 것과 지우는 것이 나뉘면 그 사이에 남이 잡을 수 있다. */
    private static final RedisScript<Long> RELEASE_IF_MINE = RedisScript.of(
            """
            if redis.call('get', KEYS[1]) == ARGV[1] then
                return redis.call('del', KEYS[1])
            end
            return 0
            """,
            Long.class);

    private final StringRedisTemplate redis;

    RedisIntegrationDisconnectLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Optional<String> tryAcquire(Duration ttl) {
        String token = UUID.randomUUID().toString();
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(KEY, token, ttl))
                ? Optional.of(token)
                : Optional.empty();
    }

    @Override
    public void release(String token) {
        redis.execute(RELEASE_IF_MINE, List.of(KEY), token);
    }
}
