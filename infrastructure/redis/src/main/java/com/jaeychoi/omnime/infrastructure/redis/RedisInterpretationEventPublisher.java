package com.jaeychoi.omnime.infrastructure.redis;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEvent;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventPublisher;

import lombok.extern.slf4j.Slf4j;

/**
 * 해석 결과를 {@code PUBLISH}로 알린다.
 *
 * <p>지금은 발행하는 워커와 구독하는 API가 같은 프로세스지만 그대로 Redis를 지난다. <b>워커를
 * 떼어낼 때 이 경로가 바뀌지 않게 하려는 것이고, SSE를 지금 넣는 진짜 이유가 그것이다.</b>
 *
 * <p>발행이 실패해도 잡은 이미 끝나 있다. 알림을 잃는 것과 결과를 잃는 것은 다르므로 예외를 올려
 * 해석을 재시도로 되돌리지 않는다 — 앱은 폴링으로 같은 결과를 얻는다.
 */
@Slf4j
final class RedisInterpretationEventPublisher implements InterpretationEventPublisher {

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final String channel;

    RedisInterpretationEventPublisher(StringRedisTemplate redis, ObjectMapper objectMapper, String channel) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.channel = channel;
    }

    @Override
    public void publish(InterpretationEvent event) {
        try {
            redis.convertAndSend(channel, objectMapper.writeValueAsString(InterpretationEventPayload.from(event)));
        } catch (JsonProcessingException | org.springframework.dao.DataAccessException notDelivered) {
            log.warn("interpretation event {} was not published: {}", event.type(), notDelivered.getMessage());
        }
    }
}
