package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokenTouchLock;

/**
 * 토큰 미리 갈아 끼우기 한 회차를 한 대만 돌게 한다. 키는 {@code integration-token-touch}이고 값은
 * 그 회차의 표식이다.
 *
 * <p>수명이 분 단위인 값이라 관계형 테이블이 아니라 Redis에 둔다 — TTL이 곧 정책이므로 만료된 잠금을
 * 훑어 지우는 청소 코드가 필요 없다. 키 하나만 건드리므로 Redis Cluster에서도 슬롯 문제가 없다.
 *
 * <p><b>{@code SET NX PX}는 Redis에서 원자적이다.</b> 같은 순간에 들어온 둘 중 값을 넣는 쪽은
 * 하나뿐이다. 있는지 보고 없으면 넣는 식으로 나누면 둘 다 통과하는 창이 생긴다.
 *
 * <p><b>놓아 줄 때는 표식을 맞춰 본다.</b> 그냥 {@code DEL}하면, 실행이 수명을 넘겨 잠금이 이미 풀리고
 * 남이 새로 잡은 뒤에 우리가 그 잠금을 지우게 된다. 그러면 두 대가 함께 도는 순간이 생겨 잠금이 없는
 * 것보다 나쁘다. 맞대 보고 지우는 일은 한 걸음이어야 하므로 스크립트로 보낸다.
 *
 * <p><b>이 잠금은 완전한 상호배제가 아니다.</b> 복제본이 여럿인 Redis에서 장애 조치가 일어나면 잠금이
 * 함께 넘어가지 않아 두 대가 같은 회차를 들 수 있다. 여기서 그것을 감수하는 이유는 <b>겹쳤을 때
 * 안전한 장치가 따로 있기 때문이다</b> — 거절 재검증이 없다면 이 정도 잠금으로는 부족하다.
 */
final class RedisIntegrationTokenTouchLock implements IntegrationTokenTouchLock {

    private static final String KEY = "integration-token-touch";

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

    RedisIntegrationTokenTouchLock(StringRedisTemplate redis) {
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
