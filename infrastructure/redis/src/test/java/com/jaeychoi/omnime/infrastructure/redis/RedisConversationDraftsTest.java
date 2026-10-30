package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.support.common.crypto.AesGcmDataCipher;
import com.jaeychoi.omnime.support.common.crypto.DataKey;

/** 대화 초안은 대화·종류마다 하나이고, 쓸 때마다 수명이 다시 걸리고, 값은 잠가서 든다. 실제 Redis로 돌린다. */
class RedisConversationDraftsTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
    private static final Duration TTL = Duration.ofHours(24);

    private static LettuceConnectionFactory connectionFactory;

    private final ObjectMapper json = new ObjectMapper();
    private StringRedisTemplate redis;
    private RedisConversationDrafts drafts;

    @BeforeEach
    void setUp() {
        if (!REDIS.isRunning()) {
            REDIS.start();
            connectionFactory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
            connectionFactory.afterPropertiesSet();
        }
        redis = new StringRedisTemplate(connectionFactory);
        redis.afterPropertiesSet();
        redis.getConnectionFactory().getConnection().serverCommands().flushAll();
        drafts = new RedisConversationDrafts(redis, json, new AesGcmDataCipher(List.of(key()), 1));
    }

    @AfterAll
    static void tearDown() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
        if (REDIS.isRunning()) {
            REDIS.stop();
        }
    }

    @Test
    void keepsOneDraftPerConversationAndKind() {
        UUID conversation = UUID.randomUUID();
        ObjectNode draft = json.createObjectNode().put("step", "MEMBERS").put("member", "민지");

        drafts.save(conversation, "roster-session", draft, TTL);

        assertThat(drafts.find(conversation, "roster-session")).contains(draft);
        assertThat(drafts.find(conversation, "other")).isEmpty();
        assertThat(drafts.find(UUID.randomUUID(), "roster-session")).isEmpty();
        drafts.delete(conversation, "roster-session");
        assertThat(drafts.find(conversation, "roster-session")).isEmpty();
    }

    @Test
    void setsTheLifetimeAgainOnEverySaveAndSealsTheValue() {
        UUID conversation = UUID.randomUUID();
        String key = RedisConversationDrafts.key(conversation, "roster-session");
        drafts.save(conversation, "roster-session", json.createObjectNode().put("member", "민지"), Duration.ofMinutes(5));

        drafts.save(conversation, "roster-session", json.createObjectNode().put("member", "민지"), TTL);

        assertThat(redis.getExpire(key))
                .isGreaterThan(Duration.ofMinutes(5).toSeconds())
                .isLessThanOrEqualTo(TTL.toSeconds());
        assertThat(redis.opsForValue().get(key)).doesNotContain("민지").doesNotContain("member");
    }

    @Test
    void readsAnUnreadableValueAsNoDraft() {
        UUID conversation = UUID.randomUUID();
        redis.opsForValue().set(RedisConversationDrafts.key(conversation, "roster-session"), "not-sealed", TTL);

        assertThat(drafts.find(conversation, "roster-session")).isEmpty();
    }

    private static DataKey key() {
        byte[] raw = new byte[DataKey.KEY_LENGTH];
        new SecureRandom().nextBytes(raw);
        return DataKey.fromBase64(1, Base64.getEncoder().encodeToString(raw));
    }
}
