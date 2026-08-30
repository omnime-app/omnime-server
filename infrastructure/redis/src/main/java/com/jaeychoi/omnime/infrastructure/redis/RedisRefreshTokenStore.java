package com.jaeychoi.omnime.infrastructure.redis;

import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

import com.jaeychoi.omnime.domain.user.auth.model.RefreshToken;
import com.jaeychoi.omnime.domain.user.auth.model.RefreshTokenRecord;
import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;

/**
 * 리프레시 토큰 저장소.
 *
 * <p>키 구조 (사용자별로 해시 태그 {@code {u:<userId>}}를 공유한다):
 *
 * <ul>
 *   <li>{@code refresh:{u:<userId>}:<random>} → {@code "<familyId>:<used>"} (TTL = 토큰 수명)
 *   <li>{@code refresh-family:{u:<userId>}:<familyId>} → 그 계열이 발급한 토큰들의 랜덤 부분 SET
 *   <li>{@code refresh-user:{u:<userId>}} → 그 사용자가 가진 계열 id들의 SET
 * </ul>
 *
 * <p>Redis는 키의 {@code { }} 안쪽만으로 해시 슬롯을 계산한다. 한 사용자의 세 키 종류를 전부 같은
 * 해시 태그로 묶어야 Redis Cluster에서 같은 슬롯(같은 노드)에 놓이고, 그래야 아래 Lua 스크립트들이
 * CROSSSLOT 오류 없이 세 키를 한 EVAL로 함께 건드릴 수 있다.
 *
 * <p>토큰 값 자체가 {@code userId(16바이트) ‖ random(32바이트)}를 Base64URL로 인코딩한 문자열이다.
 * {@code find}/{@code markUsed}는 토큰 값만 받으므로, 키를 조립하려면 값에서 userId를 꺼낼 수 있어야
 * 한다. 파싱에 실패하거나 길이가 안 맞으면 예외를 던지지 않고 조회 실패로 처리한다 — 잘못된 토큰은
 * 흔한 입력이지 예외 상황이 아니다.
 *
 * <p><b>TTL 정책</b>: 토큰 키의 TTL은 발급 시에만 설정한다. {@code find}는 순수 GET이라 TTL을 건드리지
 * 않고, {@code markUsed}는 Lua에서 {@code SET ... KEEPTTL}로 값만 바꾼다. 조회·사용 표시로 수명이
 * 늘어나는 슬라이딩 윈도우가 되면 14일 만료가 의미를 잃는다. 반대로 계열/사용자 SET의 TTL은 새 토큰이
 * 발급될 때마다 갱신한다 — 활성 세션이 계속 회전하고 있다는 뜻이므로 정당한 연장이다.
 *
 * <p><b>원자성</b>: {@code issue}는 SET+SADD+EXPIRE 5개 명령을 순서대로 실행했었다. 중간에 실패하면
 * 유효하지만 어느 계열 SET에도 속하지 않는 토큰이 남고, 재사용이 감지돼도 {@code revokeFamily}가 그
 * 토큰을 찾지 못해 폐기하지 못한다 — 회전 + 재사용 감지 설계가 통째로 뚫리는 구멍이다. {@code
 * revokeFamily}/{@code revokeAllForUser}도 SMEMBERS 후 개별 DEL이라 부분 실패 시 일부 토큰이 살아
 * 남는데, 이미 탈취가 확인된 상황이라 더 나쁘다. 네 메서드 모두 EVAL 한 번(Redis에서 원자적)으로
 * 바꿔 이 문제를 없앤다.
 */
final class RedisRefreshTokenStore implements RefreshTokenStore {

    private static final String TOKEN_PREFIX = "refresh:";
    private static final String FAMILY_PREFIX = "refresh-family:";
    private static final String USER_PREFIX = "refresh-user:";
    private static final int USER_ID_BYTES = 16;
    private static final int RANDOM_BYTES = 32;

    private static final RedisScript<Long> ISSUE_SCRIPT = new DefaultRedisScript<>(
            """
            redis.call('SET', KEYS[1], ARGV[1] .. ':false', 'EX', ARGV[2])
            redis.call('SADD', KEYS[2], ARGV[3])
            redis.call('EXPIRE', KEYS[2], ARGV[2])
            redis.call('SADD', KEYS[3], ARGV[1])
            redis.call('EXPIRE', KEYS[3], ARGV[2])
            return 1
            """,
            Long.class);

    // 직전 값이 아직 ':false'였던 요청만 회전 권리를 갖는다. SET ... KEEPTTL이라 발급 시 정한 TTL이
    // 유지된다 — 조회·사용 표시는 수명을 늘리지 않는다는 정책을 여기서도 지킨다.
    private static final RedisScript<Long> MARK_USED_SCRIPT = new DefaultRedisScript<>(
            """
            local stored = redis.call('GET', KEYS[1])
            if not stored then
              return 0
            end
            local sep = string.find(stored, ':')
            if not sep then
              return 0
            end
            local familyId = string.sub(stored, 1, sep - 1)
            local used = string.sub(stored, sep + 1)
            if used == 'true' then
              return 0
            end
            redis.call('SET', KEYS[1], familyId .. ':true', 'KEEPTTL')
            return 1
            """,
            Long.class);

    // ARGV[1] = 토큰 키 접두사(해시 태그 포함). 계열 SET의 멤버(랜덤 부분)와 이어붙여 토큰 키를
    // 재구성한다. 이 키는 KEYS[]로 미리 선언되지 않지만 KEYS[1]/KEYS[2]와 같은 해시 태그를 쓰므로
    // 항상 같은 슬롯이라 Redis Cluster에서도 안전하다.
    private static final RedisScript<Long> REVOKE_FAMILY_SCRIPT = new DefaultRedisScript<>(
            """
            local members = redis.call('SMEMBERS', KEYS[1])
            for i = 1, #members do
              redis.call('DEL', ARGV[1] .. members[i])
            end
            redis.call('DEL', KEYS[1])
            redis.call('SREM', KEYS[2], ARGV[2])
            return 1
            """,
            Long.class);

    // ARGV[1] = 계열 키 접두사, ARGV[2] = 토큰 키 접두사. 사용자의 계열들을 순회하며 각 계열이 발급한
    // 토큰까지 한 스크립트 안에서 지운다 — revokeFamily를 계열 수만큼 반복 호출하면 중간 실패 시 일부
    // 계열만 폐기되므로, 통째로 한 EVAL에 담아야 한다.
    private static final RedisScript<Long> REVOKE_ALL_FOR_USER_SCRIPT = new DefaultRedisScript<>(
            """
            local familyIds = redis.call('SMEMBERS', KEYS[1])
            for i = 1, #familyIds do
              local familyKey = ARGV[1] .. familyIds[i]
              local tokens = redis.call('SMEMBERS', familyKey)
              for j = 1, #tokens do
                redis.call('DEL', ARGV[2] .. tokens[j])
              end
              redis.call('DEL', familyKey)
            end
            redis.call('DEL', KEYS[1])
            return 1
            """,
            Long.class);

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
        byte[] randomBytes = new byte[RANDOM_BYTES];
        random.nextBytes(randomBytes);
        String tokenSuffix = encode(randomBytes);
        String value = encode(concat(uuidBytes(userId), randomBytes));

        List<String> keys = List.of(tokenKey(userId, tokenSuffix), familyKey(userId, familyId), userKey(userId));
        redis.execute(ISSUE_SCRIPT, keys, familyId.toString(), Long.toString(ttl.toSeconds()), tokenSuffix);

        return new RefreshToken(value, familyId, clock.instant().plus(ttl));
    }

    @Override
    public Optional<RefreshTokenRecord> find(String value) {
        return parseValue(value).flatMap(parsed -> Optional.ofNullable(
                        redis.opsForValue().get(tokenKey(parsed.userId(), parsed.tokenSuffix())))
                .flatMap(stored -> parseStored(value, parsed.userId(), stored)));
    }

    @Override
    public boolean markUsed(String value) {
        return parseValue(value)
                .map(parsed -> {
                    List<String> keys = List.of(tokenKey(parsed.userId(), parsed.tokenSuffix()));
                    Long result = redis.execute(MARK_USED_SCRIPT, keys);
                    return result != null && result == 1L;
                })
                .orElse(false);
    }

    @Override
    public void revokeFamily(UUID userId, UUID familyId) {
        List<String> keys = List.of(familyKey(userId, familyId), userKey(userId));
        redis.execute(REVOKE_FAMILY_SCRIPT, keys, tokenKeyPrefix(userId), familyId.toString());
    }

    @Override
    public void revokeAllForUser(UUID userId) {
        List<String> keys = List.of(userKey(userId));
        redis.execute(REVOKE_ALL_FOR_USER_SCRIPT, keys, familyKeyPrefix(userId), tokenKeyPrefix(userId));
    }

    private static String hashTag(UUID userId) {
        return "{u:" + userId + "}";
    }

    private static String tokenKeyPrefix(UUID userId) {
        return TOKEN_PREFIX + hashTag(userId) + ":";
    }

    private static String familyKeyPrefix(UUID userId) {
        return FAMILY_PREFIX + hashTag(userId) + ":";
    }

    private static String tokenKey(UUID userId, String tokenSuffix) {
        return tokenKeyPrefix(userId) + tokenSuffix;
    }

    private static String familyKey(UUID userId, UUID familyId) {
        return familyKeyPrefix(userId) + familyId;
    }

    private static String userKey(UUID userId) {
        return USER_PREFIX + hashTag(userId);
    }

    /** 테스트가 토큰 값으로부터 실제 Redis 키를 얻기 위한 패키지 전용 통로다. */
    static Optional<String> tokenKeyFor(String value) {
        return parseValue(value).map(parsed -> tokenKey(parsed.userId(), parsed.tokenSuffix()));
    }

    private static Optional<ParsedToken> parseValue(String value) {
        if (value == null) {
            return Optional.empty();
        }
        byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(value);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        if (decoded.length != USER_ID_BYTES + RANDOM_BYTES) {
            return Optional.empty();
        }

        ByteBuffer buffer = ByteBuffer.wrap(decoded);
        UUID userId = new UUID(buffer.getLong(), buffer.getLong());
        byte[] randomBytes = new byte[RANDOM_BYTES];
        buffer.get(randomBytes);

        return Optional.of(new ParsedToken(userId, encode(randomBytes)));
    }

    private static Optional<RefreshTokenRecord> parseStored(String value, UUID userId, String stored) {
        int separator = stored.indexOf(':');
        if (separator < 0) {
            return Optional.empty();
        }
        try {
            UUID familyId = UUID.fromString(stored.substring(0, separator));
            boolean used = Boolean.parseBoolean(stored.substring(separator + 1));
            return Optional.of(new RefreshTokenRecord(value, userId, familyId, used));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] uuidBytes(UUID id) {
        return ByteBuffer.allocate(USER_ID_BYTES)
                .putLong(id.getMostSignificantBits())
                .putLong(id.getLeastSignificantBits())
                .array();
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] result = new byte[first.length + second.length];
        System.arraycopy(first, 0, result, 0, first.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }

    private record ParsedToken(UUID userId, String tokenSuffix) {}
}
