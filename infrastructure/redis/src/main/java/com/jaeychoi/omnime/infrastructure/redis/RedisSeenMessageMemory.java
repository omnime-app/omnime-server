package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.List;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.integration.message.RoomMessageKey;
import com.jaeychoi.omnime.domain.integration.message.SeenMessageMemory;

/**
 * 이미 받은 메시지를 {@code SET NX EX}로 기억한다. 키 하나에 값 {@code "1"}, 수명은 설정값(하루)이다.
 *
 * <p><b>{@code SET NX}는 Redis에서 원자적이다.</b> Webex가 같은 메시지를 사람마다 따로 보내 거의 같은
 * 순간에 여러 통이 닿아도 값을 넣는 쪽은 하나뿐이다. 있는지 보고 없으면 넣는 식으로 나누면 둘 다 통과하는
 * 창이 생긴다.
 *
 * <p><b>키는 좌표의 SHA-256이다</b>({@link HashedRedisKey}). 방 id도 메시지 id도 그대로 적지 않는다.
 *
 * <p>TTL이 곧 정책이다. 만료된 기억을 훑어 지우는 청소 코드가 없다.
 */
final class RedisSeenMessageMemory implements SeenMessageMemory {

    private static final String KEY_PREFIX = "omnime:integration:seen:";
    private static final String SEEN = "1";

    private final StringRedisTemplate redis;
    private final Duration retention;

    RedisSeenMessageMemory(StringRedisTemplate redis, Duration retention) {
        this.redis = redis;
        this.retention = retention;
    }

    @Override
    public boolean rememberFirstSighting(RoomMessageKey key) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(redisKey(key), SEEN, retention));
    }

    @Override
    public void forget(RoomMessageKey key) {
        redis.delete(redisKey(key));
    }

    static String redisKey(RoomMessageKey key) {
        return new HashedRedisKey(KEY_PREFIX, List.of(key.providerKey(), key.externalRoomId(), key.externalMessageId()))
                .value();
    }
}
