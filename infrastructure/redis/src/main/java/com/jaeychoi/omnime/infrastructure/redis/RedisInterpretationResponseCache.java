package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.Optional;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationResponseCache;

import lombok.extern.slf4j.Slf4j;

/**
 * 모델의 답을 지시문·입력 해시마다 붙잡아 둔다. 키는 {@code interpretation-response:<해시>}다.
 *
 * <p>노리는 것은 <b>한 대화방의 형제 잡들</b>이다. 방 하나에 사용자가 셋이면 같은 문장으로 잡이 셋
 * 생기고, 그것들이 워커 루프에서 잇달아 돌면서 같은 답을 세 번 사 온다. 수명이 짧은 이유가 여기 있다 —
 * 오래 살릴 이유가 없고, 지시문에 분 단위 기준 시각이 들어 있어 어차피 그 분이 지나면 아무도 같은
 * 키를 만들지 못한다.
 *
 * <p><b>어떤 실패도 위로 올리지 않는다.</b> 이것은 비용을 아끼는 장치이지 해석의 전제가 아니다.
 * Redis가 죽었다고 해석이 멈추면, 아끼려던 것보다 훨씬 큰 것을 잃는다. 못 찾은 것처럼 굴면 예전과
 * 똑같이 동작한다.
 *
 * <p>값은 {@link AiResponse}를 그대로 JSON으로 적는다. 본문만 담지 않는 이유는 <b>어느 모델이
 * 답했는지가 제안과 함께 남아야 하기 때문이다</b> — 폴백이 다른 모델로 답했을 수 있고, 캐시에서 꺼낸
 * 답이 그 사실을 잃으면 잘못 읽힌 해석을 나중에 열어 봐도 어느 모델의 답인지 알 수 없다.
 */
@Slf4j
final class RedisInterpretationResponseCache implements InterpretationResponseCache {

    private static final String PREFIX = "interpretation-response:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final Duration ttl;

    RedisInterpretationResponseCache(StringRedisTemplate redis, ObjectMapper objectMapper, Duration ttl) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.ttl = ttl;
    }

    @Override
    public Optional<AiResponse> find(String key) {
        try {
            return Optional.ofNullable(redis.opsForValue().get(PREFIX + key)).map(this::parse);
        } catch (DataAccessException | IllegalArgumentException unavailable) {
            log.warn("interpretation response cache read skipped: {}", unavailable.toString());
            return Optional.empty();
        }
    }

    /**
     * 이미 있으면 덮지 않는다. 같은 키의 값은 같아야 하므로 덮어써도 내용은 같지만, 수명을 미루면
     * 형제 잡을 위한 짧은 창이 조회 때마다 늘어난다.
     */
    @Override
    public void put(String key, AiResponse response) {
        try {
            redis.opsForValue().setIfAbsent(PREFIX + key, objectMapper.writeValueAsString(response), ttl);
        } catch (JsonProcessingException | DataAccessException | IllegalArgumentException unavailable) {
            log.warn("interpretation response cache write skipped: {}", unavailable.toString());
        }
    }

    /** 읽어 온 값이 깨져 있으면 없는 것으로 본다. 판이 바뀐 뒤 남은 값이 여기로 온다. */
    private AiResponse parse(String stored) {
        try {
            return objectMapper.readValue(stored, AiResponse.class);
        } catch (JsonProcessingException malformed) {
            log.warn("interpretation response cache entry ignored: {}", malformed.toString());
            return null;
        }
    }
}
