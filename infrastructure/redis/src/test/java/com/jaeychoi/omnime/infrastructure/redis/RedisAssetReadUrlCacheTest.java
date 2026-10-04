package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.jaeychoi.omnime.domain.asset.PresignedRead;

/**
 * 캐시가 지켜야 할 것은 둘이다 — 같은 객체에 같은 주소를 주는 것, 그리고 <b>캐시가 주소보다 먼저
 * 죽는 것</b>. 두 번째를 거꾸로 하면 창의 끝에서 거의 죽은 주소를 나눠 주게 되고, 그건 캐시가 없는
 * 것보다 나쁘다. TTL 계산은 인메모리 페이크로는 증명되지 않으므로 실제 Redis로 돌린다.
 */
class RedisAssetReadUrlCacheTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final Duration URL_TTL = Duration.ofHours(24);
    private static final Duration MARGIN = Duration.ofHours(3);
    private static final String OBJECT_KEY = "user-1/asset-1.jpg";

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private RedisAssetReadUrlCache cache;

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
        cache = new RedisAssetReadUrlCache(redis, MARGIN, Clock.fixed(NOW, ZoneOffset.UTC));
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

    /** 사람 목록의 사진 여럿을 한 번에 묻는다. 없는 키와 형식이 깨진 값은 빠질 뿐이다. */
    @Test
    void findsManyAtOnceLeavingOutMissingAndBrokenEntries() {
        PresignedRead first = signed("?sig=1");
        PresignedRead second = signed("?sig=2");
        cache.putIfAbsent("user-1/a.jpg", first);
        cache.putIfAbsent("user-2/b.jpg", second);
        redis.opsForValue().set("asset-read-url:user-3/broken.jpg", "not-a-value");

        assertThat(cache.findAll(List.of("user-1/a.jpg", "user-2/b.jpg", "user-3/broken.jpg", "user-4/none.jpg")))
                .containsExactly(Map.entry("user-1/a.jpg", first), Map.entry("user-2/b.jpg", second));
        assertThat(cache.findAll(List.of())).isEmpty();
    }

    @Test
    void handsBackTheSameUrlAndExpiryItWasGiven() {
        PresignedRead read = signed("?sig=1");

        cache.putIfAbsent(OBJECT_KEY, read);

        assertThat(cache.find(OBJECT_KEY)).contains(read);
    }

    /**
     * 24시간짜리 주소를 3시간 여유로 담으면 캐시는 21시간이다. 창의 맨 끝에 받아 간 주소도 최소
     * 3시간은 살아 있다는 것이 이 숫자의 뜻이다.
     */
    @Test
    void expiresThreeHoursBeforeTheUrlItHolds() {
        cache.putIfAbsent(OBJECT_KEY, signed("?sig=1"));

        Long ttl = redis.getExpire("asset-read-url:" + OBJECT_KEY);

        assertThat(ttl).isNotNull().isEqualTo(URL_TTL.minus(MARGIN).toSeconds());
    }

    /**
     * 조회마다 수명을 밀면 자주 보는 사진의 주소가 영원히 갱신되지 않고, 언젠가 만료된 주소를 캐시가
     * 계속 내주게 된다. 두 번째 저장은 값도 수명도 건드리지 않는다.
     */
    @Test
    void doesNotExtendTheWindowWhenTheSameObjectIsAskedAgain() {
        PresignedRead first = signed("?sig=1");
        cache.putIfAbsent(OBJECT_KEY, first);
        Long ttlAfterFirst = redis.getExpire("asset-read-url:" + OBJECT_KEY);

        PresignedRead returned = cache.putIfAbsent(OBJECT_KEY, signed("?sig=2"));

        assertThat(returned).as("동시에 둘이 서명해도 둘 다 같은 주소를 받는다").isEqualTo(first);
        assertThat(redis.getExpire("asset-read-url:" + OBJECT_KEY)).isEqualTo(ttlAfterFirst);
    }

    /** 남은 수명이 여유분보다 짧은 주소는 담지 않는다. 담아 봐야 곧 죽을 주소를 나눠 주게 된다. */
    @Test
    void refusesToCacheAUrlThatIsAlreadyNearlyDead() {
        PresignedRead nearlyDead =
                new PresignedRead(URI.create("https://bucket.example/a.jpg?sig=1"), NOW.plus(Duration.ofHours(2)));

        PresignedRead returned = cache.putIfAbsent(OBJECT_KEY, nearlyDead);

        assertThat(returned).isEqualTo(nearlyDead);
        assertThat(cache.find(OBJECT_KEY)).isEmpty();
    }

    /** 만료가 없는 공개 자산의 주소는 늘 같다. 캐시할 것이 없다. */
    @Test
    void doesNotCacheAPermanentPublicUrl() {
        PresignedRead permanent = new PresignedRead(URI.create("https://cdn.example/icons/slack.png"), null);

        assertThat(cache.putIfAbsent(OBJECT_KEY, permanent)).isEqualTo(permanent);
        assertThat(cache.find(OBJECT_KEY)).isEmpty();
    }

    /** 형식이 깨진 값은 예외가 아니라 캐시 미스다. 새로 서명하면 되는 일이다. */
    @Test
    void treatsAMalformedValueAsAMiss() {
        redis.opsForValue().set("asset-read-url:" + OBJECT_KEY, "https://bucket.example/a.jpg");

        assertThat(cache.find(OBJECT_KEY)).isEmpty();
    }

    /** 캐시에 없는 객체는 빈 값이다. */
    @Test
    void returnsNothingForAnObjectThatWasNeverSigned() {
        assertThat(cache.find("user-2/never.jpg")).isEmpty();
    }

    private static PresignedRead signed(String signature) {
        return new PresignedRead(URI.create("https://bucket.example/" + OBJECT_KEY + signature), NOW.plus(URL_TTL));
    }
}
