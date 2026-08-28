package com.jaeychoi.omnime.infrastructure.redis;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.user.RefreshToken;
import com.jaeychoi.omnime.domain.user.RefreshTokenRecord;
import com.jaeychoi.omnime.domain.user.RefreshTokenStore;

/**
 * 리프레시 토큰 저장소.
 *
 * <p>키 구조:
 *
 * <ul>
 *   <li>{@code refresh:{value}} → {@code userId:familyId:used} (TTL = 토큰 수명)
 *   <li>{@code refresh-family:{familyId}} → 그 계열이 발급한 토큰 값들의 SET
 *   <li>{@code refresh-user:{userId}} → 그 사용자가 가진 계열 id들의 SET
 * </ul>
 *
 * <p>계열 SET이 있어야 재사용 감지 시 계열 전체를 지울 수 있다. 토큰 하나만 지우면 공격자가 이미
 * 받아 간 다른 회전본이 살아남는다. 사용자 SET이 있어야 회원 탈퇴처럼 한 사용자의 모든 계열(여러
 * 기기에서의 로그인)을 한 번에 폐기할 수 있다 — familyId만으로는 그 계열이 누구 것인지 역으로
 * 찾을 수 없다.
 */
final class RedisRefreshTokenStore implements RefreshTokenStore {

    private static final String TOKEN_PREFIX = "refresh:";
    private static final String FAMILY_PREFIX = "refresh-family:";
    private static final String USER_PREFIX = "refresh-user:";
    private static final int TOKEN_BYTES = 32;

    private final StringRedisTemplate redis;
    private final Duration ttl;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    RedisRefreshTokenStore(StringRedisTemplate redis, Duration ttl, Clock clock) {
        this.redis = redis;
        this.ttl = ttl;
        this.clock = clock;
    }

    @Override
    public RefreshToken issue(UUID userId, UUID familyId) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        redis.opsForValue().set(TOKEN_PREFIX + value, userId + ":" + familyId + ":false", ttl);
        redis.opsForSet().add(FAMILY_PREFIX + familyId, value);
        redis.expire(FAMILY_PREFIX + familyId, ttl);
        redis.opsForSet().add(USER_PREFIX + userId, familyId.toString());
        redis.expire(USER_PREFIX + userId, ttl);

        return new RefreshToken(value, familyId, clock.instant().plus(ttl));
    }

    @Override
    public Optional<RefreshTokenRecord> find(String value) {
        return Optional.ofNullable(redis.opsForValue().get(TOKEN_PREFIX + value))
                .map(stored -> parse(value, stored));
    }

    /**
     * {@code false → true} 전이를 원자적으로 수행한다.
     *
     * <p>{@code setIfPresent}가 SETXX 한 번으로 끝나므로, 동시에 들어온 두 요청 중 정확히 한 쪽만
     * 직전 값이 {@code false}인 상태를 본다. 읽고 나서 쓰면 둘 다 통과할 수 있다.
     */
    @Override
    public boolean markUsed(String value) {
        String key = TOKEN_PREFIX + value;
        String stored = redis.opsForValue().getAndExpire(key, ttl);
        if (stored == null) {
            return false;
        }

        RefreshTokenRecord record = parse(value, stored);
        if (record.used()) {
            return false;
        }

        String previous = redis.opsForValue().getAndSet(key, record.userId() + ":" + record.familyId() + ":true");
        redis.expire(key, ttl);

        // getAndSet이 돌려준 직전 값이 아직 false였던 쪽만 회전 권리를 갖는다.
        return previous != null && previous.endsWith(":false");
    }

    @Override
    public void revokeFamily(UUID familyId) {
        String familyKey = FAMILY_PREFIX + familyId;
        Set<String> members = redis.opsForSet().members(familyKey);
        if (members != null) {
            members.forEach(value -> redis.delete(TOKEN_PREFIX + value));
        }
        redis.delete(familyKey);
    }

    @Override
    public void revokeAllForUser(UUID userId) {
        String userKey = USER_PREFIX + userId;
        Set<String> familyIds = redis.opsForSet().members(userKey);
        if (familyIds != null) {
            familyIds.forEach(familyId -> revokeFamily(UUID.fromString(familyId)));
        }
        redis.delete(userKey);
    }

    private static RefreshTokenRecord parse(String value, String stored) {
        String[] parts = stored.split(":");
        if (parts.length != 3) {
            throw new IllegalStateException("Malformed refresh token record");
        }
        return new RefreshTokenRecord(
                value, UUID.fromString(parts[0]), UUID.fromString(parts[1]), Boolean.parseBoolean(parts[2]));
    }
}
