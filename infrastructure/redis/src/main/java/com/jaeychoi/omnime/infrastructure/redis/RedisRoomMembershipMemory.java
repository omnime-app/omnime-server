package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.integration.message.membership.RoomMemberKey;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipMemory;

/**
 * 구성원 확인의 답을 수명이 붙은 키 하나로 기억한다. 값은 {@code "1"}(구성원)·{@code "0"}(아님)이고 수명은
 * 설정값(10분)이다. 키는 좌표의 SHA-256이다({@link HashedRedisKey}) — 방 id도 연동 id도 그대로 적지 않는다.
 *
 * <p>TTL이 곧 정책이다. 수명이 지나면 다음 메시지에서 제공자에게 다시 묻는다.
 */
final class RedisRoomMembershipMemory implements RoomMembershipMemory {

    private static final String KEY_PREFIX = "omnime:integration:membership:";
    private static final String MEMBER = "1";
    private static final String NOT_MEMBER = "0";

    private final StringRedisTemplate redis;
    private final Duration retention;

    RedisRoomMembershipMemory(StringRedisTemplate redis, Duration retention) {
        this.redis = redis;
        this.retention = retention;
    }

    @Override
    public Optional<Boolean> recall(RoomMemberKey key) {
        String value = redis.opsForValue().get(redisKey(key));
        if (MEMBER.equals(value)) {
            return Optional.of(true);
        }
        return NOT_MEMBER.equals(value) ? Optional.of(false) : Optional.empty();
    }

    @Override
    public void remember(RoomMemberKey key, boolean member) {
        redis.opsForValue().set(redisKey(key), member ? MEMBER : NOT_MEMBER, retention);
    }

    static String redisKey(RoomMemberKey key) {
        return new HashedRedisKey(
                        KEY_PREFIX,
                        List.of(
                                key.providerKey(),
                                key.externalRoomId(),
                                key.connectionId().toString()))
                .value();
    }
}
