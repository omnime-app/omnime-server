package com.jaeychoi.omnime.infrastructure.redis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;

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
 * <p><b>키는 좌표의 SHA-256이다.</b> 방 id도 메시지 id도 그대로 적지 않는다 — 본문이 아니어도 누가 어느
 * 방에서 언제 말했는지를 이어 붙일 실마리다. 해시로 두면 같은 좌표인지만 견줄 수 있다. 제공자마다 id에
 * 쓰는 글자가 달라({@code :}, {@code #}, {@code .}) 이어 붙인 문자열이 서로 겹칠 수 있는 것도 함께 막는다.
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
        // 구분자로 NUL을 쓴다. 제공자 id에 나오지 않는 글자라 "a:b"+"c"와 "a"+"b:c"가 같은 해시가 되지 않는다.
        String coordinate = key.providerKey() + '\0' + key.externalRoomId() + '\0' + key.externalMessageId();
        return KEY_PREFIX + HexFormat.of().formatHex(sha256(coordinate));
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException("SHA-256 is required to key seen messages", missing);
        }
    }
}
