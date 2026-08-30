package com.jaeychoi.omnime.infrastructure.redis;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEvent;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventSubscriber;

import lombok.extern.slf4j.Slf4j;

/**
 * 발행된 사건을 받아 넘긴다. 받는 쪽은 API 프로세스가 열어 둔 SSE 스트림이다.
 *
 * <p>Redis pub/sub은 <b>구독하고 있는 동안만</b> 전달한다. 끊겨 있던 사이의 사건은 오지 않으므로
 * 앱은 폴링({@code GET /v1/interpretation-jobs/{id}})을 포기할 수 없다 — SSE는 빨리 알리는 수단이지
 * 유일한 전달 경로가 아니다.
 */
@Slf4j
final class RedisInterpretationEventSubscriber implements InterpretationEventSubscriber {

    private final RedisMessageListenerContainer listeners;
    private final ObjectMapper objectMapper;
    private final String channel;

    RedisInterpretationEventSubscriber(
            RedisMessageListenerContainer listeners, ObjectMapper objectMapper, String channel) {
        this.listeners = listeners;
        this.objectMapper = objectMapper;
        this.channel = channel;
    }

    @Override
    public void subscribe(Consumer<InterpretationEvent> listener) {
        listeners.addMessageListener(
                (message, pattern) -> deliver(listener, new String(message.getBody(), StandardCharsets.UTF_8)),
                ChannelTopic.of(channel));
    }

    private void deliver(Consumer<InterpretationEvent> listener, String body) {
        InterpretationEvent event;
        try {
            event = objectMapper
                    .readValue(body, InterpretationEventPayload.class)
                    .toDomain();
        } catch (com.fasterxml.jackson.core.JsonProcessingException | IllegalArgumentException unreadable) {
            // 우리가 보낸 모양이 아니다. 구독 자체를 세우지 않고 그 하나만 버린다.
            log.warn("interpretation event could not be read: {}", unreadable.getMessage());
            return;
        }
        listener.accept(event);
    }
}
