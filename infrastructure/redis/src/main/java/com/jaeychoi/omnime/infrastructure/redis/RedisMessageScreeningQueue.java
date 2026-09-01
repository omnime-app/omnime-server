package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.Optional;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.message.MessageScreeningQueue;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;

import lombok.extern.slf4j.Slf4j;

/**
 * {@code LPUSH} / {@code BRPOP}으로 만든 선별 대기열. 해석 대기열과 같은 모양이지만 <b>싣는 것이
 * 다르다</b> — 저쪽은 잡 id 하나이고 이쪽은 메시지 전체다. 판정이 저장 앞에 서면서 이 큐에 실릴
 * 시점에는 우리 쪽 id가 아직 없다.
 *
 * <p>그래서 이 큐가 통과 전 메시지의 <b>유일한 보관처</b>다. 꺼낸 뒤 워커가 죽으면 되찾을 곳이 없고,
 * 그 유실을 감수한 이유는 {@link MessageScreeningQueue}에 적어 뒀다.
 *
 * <p><b>본문이 Redis에 놓인다.</b> 키에 TTL을 걸지 않는다 — 걸면 워커가 잠깐 밀렸을 때 대기열이 통째로
 * 증발한다. 값은 워커가 {@code BRPOP}으로 꺼내는 순간 사라지므로 정상 상태에서 머무는 시간은 밀리초
 * 단위이고, 남는 것은 AOF에 적힌 그 쓰기뿐이다.
 *
 * <p>해석 대기열과 키를 나누는 이유는 두 워커가 서로의 일을 꺼내면 안 되기 때문이다. 실린 값의 모양이
 * 아예 달라 섞이면 역직렬화부터 깨진다.
 */
@Slf4j
final class RedisMessageScreeningQueue implements MessageScreeningQueue {

    private static final String KEY = "omnime:interpretation:screening";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    RedisMessageScreeningQueue(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public void submit(ScreeningCandidate candidate) {
        try {
            redis.opsForList()
                    .leftPush(KEY, objectMapper.writeValueAsString(ScreeningCandidatePayload.from(candidate)));
        } catch (JsonProcessingException notSerializable) {
            // 부르는 쪽이 이것을 "싣지 못했다"로 읽고 그 메시지 하나만 버린다. 웹훅은 정상으로 끝난다.
            throw new IllegalStateException("screening candidate could not be serialized", notSerializable);
        }
    }

    @Override
    public Optional<ScreeningCandidate> poll(Duration timeout) {
        String payload = redis.opsForList().rightPop(KEY, timeout);
        if (payload == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper
                    .readValue(payload, ScreeningCandidatePayload.class)
                    .toDomain());
        } catch (JsonProcessingException | IllegalArgumentException malformed) {
            // 우리가 넣은 모양이 아니다. 워커를 세우지 않고 그 하나만 버린다. 본문이 실린 값이므로
            // 무엇이 들어 있었는지는 로그에 적지 않는다.
            log.warn("screening queue held a value this worker could not read");
            return Optional.empty();
        }
    }
}
