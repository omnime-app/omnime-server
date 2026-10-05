package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationRequest;
import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationRequestStore;

/**
 * 인가 흐름의 {@code state}를 콜백까지 붙잡아 두는 저장소.
 *
 * <p>키는 {@code integration-auth:<state>}이고 값은 {@code <userId>:<providerKey>:<만료 epoch초>}다.
 * 수명이 분 단위인 값이라 관계형 테이블이 아니라 Redis에 둔다 — TTL이 곧 만료 정책이므로 만료 컬럼을
 * 훑어 지우는 청소 코드가 필요 없다.
 *
 * <p><b>1회성</b>: {@code GETDEL}은 Redis에서 원자적이다. 같은 {@code state}로 두 콜백이 동시에 들어와도
 * 값을 받는 쪽은 하나뿐이다. 읽고 나서 지우면 둘 다 통과하는 창이 생긴다.
 *
 * <p>{@code state}는 예측 불가능한 난수라 사용자별 해시 태그를 붙이지 않는다 — 키 하나만 건드리므로
 * Redis Cluster에서도 슬롯 문제가 없다.
 */
final class RedisAuthorizationRequestStore implements AuthorizationRequestStore {

    private static final String PREFIX = "integration-auth:";
    private static final String SEPARATOR = ":";
    private static final int FIELD_COUNT = 4;

    private final StringRedisTemplate redis;
    private final Duration ttl;

    RedisAuthorizationRequestStore(StringRedisTemplate redis, Duration ttl) {
        this.redis = redis;
        this.ttl = ttl;
    }

    @Override
    public void save(AuthorizationRequest request) {
        String value = String.join(
                SEPARATOR,
                request.userId().toString(),
                request.providerKey(),
                Long.toString(request.expiresAt().getEpochSecond()),
                request.teamId().toString());
        redis.opsForValue().set(key(request.state()), value, ttl);
    }

    @Override
    public Optional<AuthorizationRequest> consume(String state) {
        if (state == null || state.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(redis.opsForValue().getAndDelete(key(state)))
                .flatMap(stored -> parse(state, stored));
    }

    /** 형식이 깨진 값은 예외가 아니라 조회 실패로 다룬다. 콜백은 아무 문자열이나 들고 올 수 있다. */
    private static Optional<AuthorizationRequest> parse(String state, String stored) {
        String[] fields = stored.split(SEPARATOR, FIELD_COUNT);
        if (fields.length != FIELD_COUNT) {
            return Optional.empty();
        }
        try {
            // 모임에 붙이기 전(필드 셋)의 값은 붙일 모임을 몰라 쓰지 않는다 — 10분이면 사라진다.
            return Optional.of(new AuthorizationRequest(
                    state,
                    UUID.fromString(fields[0]),
                    UUID.fromString(fields[3]),
                    fields[1],
                    Instant.ofEpochSecond(Long.parseLong(fields[2]))));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static String key(String state) {
        return PREFIX + state;
    }
}
