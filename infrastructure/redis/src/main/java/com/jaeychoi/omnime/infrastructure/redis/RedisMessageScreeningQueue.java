package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.integration.message.MessageScreeningQueue;

import lombok.extern.slf4j.Slf4j;

/**
 * {@code LPUSH} / {@code BRPOP}으로 만든 선별 대기열. 해석 대기열과 같은 모양이고 같은 이유로
 * <b>메시지 id만</b> 싣는다 — 본문도 벡터도 DB에 있고, 큐가 통째로 사라져도 복구 스윕이
 * {@code screening_status}를 보고 다시 채운다.
 *
 * <p>해석 대기열과 키를 나누는 이유는 두 워커가 서로의 일을 꺼내면 안 되기 때문이다. 실린 값이
 * 한쪽은 잡 id이고 다른 쪽은 메시지 id라, 섞이면 존재하지 않는 id를 조회하고 조용히 버려진다.
 */
@Slf4j
final class RedisMessageScreeningQueue implements MessageScreeningQueue {

    private static final String KEY = "omnime:interpretation:screening";

    private final StringRedisTemplate redis;

    RedisMessageScreeningQueue(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void submit(UUID receivedMessageId) {
        redis.opsForList().leftPush(KEY, receivedMessageId.toString());
    }

    @Override
    public Optional<UUID> poll(Duration timeout) {
        String messageId = redis.opsForList().rightPop(KEY, timeout);
        if (messageId == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(messageId));
        } catch (IllegalArgumentException malformed) {
            // 우리가 넣은 값이 아니다. 워커를 세우지 않고 그 하나만 버린다.
            log.warn("screening queue held a value that is not a message id");
            return Optional.empty();
        }
    }
}
