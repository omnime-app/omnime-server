package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.support.common.crypto.AesGcmDataCipher;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;
import com.jaeychoi.omnime.support.common.crypto.DataKey;

/**
 * <b>Redis에 무엇이 적히는지</b>가 확인하려는 것이라 실제 Redis에 건다. 담기는 값은 모델 원응답
 * 전문이고, 이 Redis는 {@code --appendonly yes}로 디스크에 쓴다 — DB의 같은 값을 잠그고 여기를 두면
 * redis VM의 디스크 한 장에서 같은 글이 그대로 읽힌다.
 */
class RedisInterpretationResponseCacheTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private DataCipher cipher;
    private RedisInterpretationResponseCache cache;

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
        cipher = new AesGcmDataCipher(List.of(aKey(1)), 1);
        cache = new RedisInterpretationResponseCache(redis, new ObjectMapper(), cipher, Duration.ofMinutes(10));
    }

    @AfterAll
    static void tearDown() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
        REDIS.stop();
    }

    private static final AiResponse ANSWER = new AiResponse(
            "{\"events\":[{\"schedule\":{\"title\":\"산부인과 진료\",\"location\":\"3층 접수처\"}}]}", "openai/gpt-4.1-mini");

    @Test
    void whatLandsInRedisIsNotThePlainAnswer() {
        cache.put("abc", ANSWER);

        String stored = redis.opsForValue().get("interpretation-response:abc");

        assertThat(stored).isNotNull().doesNotContain("산부인과").doesNotContain("접수처");
    }

    @Test
    void readsBackTheWholeAnswerIncludingWhichModelAnswered() {
        cache.put("abc", ANSWER);

        assertThat(cache.find("abc")).contains(ANSWER);
    }

    /**
     * 사용량 칸이 생기기 전에 적힌 값도 그대로 읽힌다. 배포 직후 10분 동안은 캐시에 옛 모양이 남아 있다 —
     * 못 읽으면 그만큼 모델을 다시 부를 뿐이지만, 읽히는 편이 맞다.
     */
    @Test
    void readsAnAnswerStoredBeforeUsageWasRecorded() throws Exception {
        String before = new ObjectMapper()
                .writeValueAsString(Map.of("content", "{\"events\":[]}", "model", "openai/gpt-4.1-mini"));
        redis.opsForValue()
                .set("interpretation-response:abc", Base64.getEncoder().encodeToString(cipher.seal(before)));

        assertThat(cache.find("abc")).contains(new AiResponse("{\"events\":[]}", "openai/gpt-4.1-mini"));
    }

    @Test
    void anAnswerThatWasNeverStoredIsNotFound() {
        assertThat(cache.find("nothing-here")).isEmpty();
    }

    /**
     * <b>못 푸는 것은 실패가 아니라 못 찾은 것이다.</b> 이것은 값을 아끼는 장치일 뿐이라, 없는 셈 치면
     * 모델을 한 번 더 부르고 그것이 캐시가 없던 시절의 동작이다. DB에서 못 푸는 것은 데이터를 잃는
     * 일이지만 여기서는 값을 조금 더 쓰는 일이다.
     */
    @Test
    void anEntrySealedWithAKeyWeNoLongerHaveIsSimplyAMiss() {
        DataCipher otherKey = new AesGcmDataCipher(List.of(aKey(2)), 2);
        RedisInterpretationResponseCache before =
                new RedisInterpretationResponseCache(redis, new ObjectMapper(), otherKey, Duration.ofMinutes(10));
        before.put("abc", ANSWER);

        assertThat(cache.find("abc")).isEmpty();
    }

    @Test
    void somethingThatIsNotAnEnvelopeIsSimplyAMiss() {
        redis.opsForValue().set("interpretation-response:abc", "그냥 적힌 글");

        assertThat(cache.find("abc")).isEmpty();
    }

    /** 이미 있으면 덮지 않는다. 덮으면 형제 잡을 위한 짧은 창이 조회 때마다 늘어난다. */
    @Test
    void doesNotOverwriteWhatIsAlreadyThere() {
        cache.put("abc", ANSWER);
        String first = redis.opsForValue().get("interpretation-response:abc");

        cache.put("abc", new AiResponse("{\"events\":[]}", "other"));

        assertThat(redis.opsForValue().get("interpretation-response:abc")).isEqualTo(first);
    }

    private static DataKey aKey(int version) {
        byte[] raw = new byte[DataKey.KEY_LENGTH];
        new SecureRandom().nextBytes(raw);
        return DataKey.fromBase64(version, Base64.getEncoder().encodeToString(raw));
    }
}
