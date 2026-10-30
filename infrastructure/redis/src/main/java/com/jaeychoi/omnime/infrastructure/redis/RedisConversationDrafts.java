package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationDrafts;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 대화 초안(근무표 만들기 세션 등)을 수명이 붙은 키 하나로 든다. 키는 {@code omnime:assistant:draft:<종류>:<대화 id>}이고 값은 초안 JSON을
 * {@link DataCipher}로 잠근 봉투(Base64)다 — 모임 멤버 이름·근무 규칙이 들어 있다. 대화 id는 난수라 그대로 적는다.
 *
 * <p><b>수명이 곧 정책이다.</b> 쓸 때마다 {@code SET … EX}로 수명을 다시 건다 — 마지막으로 고친 때부터 수명이 지나면 Redis가 지운다. 청소
 * 코드가 없다. 열 수 없는 봉투(열쇠가 바뀐 옛 값)는 없는 것으로 다룬다 — 세션을 처음부터 다시 하면 된다.
 */
final class RedisConversationDrafts implements ConversationDrafts {

    private static final String PREFIX = "omnime:assistant:draft:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final DataCipher cipher;

    RedisConversationDrafts(StringRedisTemplate redis, ObjectMapper objectMapper, DataCipher cipher) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.cipher = cipher;
    }

    @Override
    public Optional<JsonNode> find(UUID conversationId, String kind) {
        String sealed = redis.opsForValue().get(key(conversationId, kind));
        if (sealed == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(
                    objectMapper.readTree(cipher.open(Base64.getDecoder().decode(sealed))));
        } catch (RuntimeException | JsonProcessingException unreadable) {
            return Optional.empty();
        }
    }

    @Override
    public void save(UUID conversationId, String kind, JsonNode draft, Duration ttl) {
        String sealed;
        try {
            sealed = Base64.getEncoder().encodeToString(cipher.seal(objectMapper.writeValueAsString(draft)));
        } catch (JsonProcessingException invalid) {
            throw new IllegalArgumentException("conversation draft is not serializable", invalid);
        }
        redis.opsForValue().set(key(conversationId, kind), sealed, ttl);
    }

    @Override
    public void delete(UUID conversationId, String kind) {
        redis.delete(key(conversationId, kind));
    }

    static String key(UUID conversationId, String kind) {
        return PREFIX + kind + ":" + conversationId;
    }
}
