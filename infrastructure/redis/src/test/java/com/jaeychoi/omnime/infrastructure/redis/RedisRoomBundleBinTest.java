package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.message.bundle.BundleContextMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.BundledMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.RecentMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundle;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleKey;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleRules;
import com.jaeychoi.omnime.support.common.crypto.AesGcmDataCipher;
import com.jaeychoi.omnime.support.common.crypto.DataKey;

/**
 * 방 묶음 통을 실제 Redis로 본다. 한 묶음을 한 번만 내주는 것은 Lua의 원자성에 달려 있어 인메모리 대역으로는 검증되지 않는다. 읽을 때의
 * 규칙(조용함·가득 참·너무 김)은 도메인 쪽 시험이 시계를 쥐고 본다 — 여기서는 같은 규칙이 Redis에서도 같은 답을 내는지와, 동시에
 * 집는 둘 중 하나만 받는지, 글이 잠겨 있는지를 본다.
 */
class RedisRoomBundleBinTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
    private static final Instant NOW = Instant.parse("2026-09-28T00:00:00Z");
    private static final RoomBundleRules RULES = new RoomBundleRules(
            Duration.ofMinutes(3),
            20,
            Duration.ofMinutes(10),
            3,
            Duration.ofDays(1),
            Duration.ofHours(1),
            Duration.ofMinutes(5));
    private static final RoomBundleKey ROOM = new RoomBundleKey("slack", "C-secret-room");
    private static final UUID CONNECTION = UUID.randomUUID();

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private RedisRoomBundleBin bin;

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
        bin = new RedisRoomBundleBin(redis, new ObjectMapper(), new AesGcmDataCipher(List.of(key()), 1));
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
    void holdsTheBundleUntilTheRoomIsQuietThenHandsItOutWithEverything() {
        UUID bundleId = UUID.randomUUID();
        bin.append(ROOM, bundleId, message("m1", "U-kim", NOW), NOW, RULES);
        bin.append(ROOM, UUID.randomUUID(), message("m2", "U-lee", NOW.plusSeconds(60)), NOW.plusSeconds(60), RULES);

        assertThat(bin.dueRooms(NOW.plusSeconds(60 + 179), 10)).isEmpty();
        assertThat(bin.claim(ROOM, NOW.plusSeconds(60 + 179)))
                .as("아직 조용해지지 않았다")
                .isEmpty();
        assertThat(bin.dueRooms(NOW.plusSeconds(60 + 180), 10)).containsExactly(ROOM);

        RoomBundle bundle = bin.claim(ROOM, NOW.plusSeconds(60 + 180)).orElseThrow();

        assertThat(bundle.id()).as("통이 열릴 때의 id").isEqualTo(bundleId);
        assertThat(bundle.room()).isEqualTo(ROOM);
        assertThat(bundle.openedAt()).isEqualTo(NOW);
        assertThat(bundle.messages())
                .extracting(
                        BundledMessage::externalMessageId, BundledMessage::text, BundledMessage::recipientConnectionIds)
                .containsExactly(tuple("m1", "말 m1", List.of(CONNECTION)), tuple("m2", "말 m2", List.of(CONNECTION)));
        assertThat(bundle.pseudonyms().of(bundle.messages().getFirst().speakerKey()))
                .isEqualTo("A");
        assertThat(bundle.pseudonyms().of(bundle.messages().getLast().speakerKey()))
                .isEqualTo("B");
        assertThat(bin.dueRooms(NOW.plus(Duration.ofDays(1)), 10))
                .as("내준 방은 더 집을 것이 없다")
                .isEmpty();
    }

    @Test
    void handsOutRightAwayOnceTwentyMessagesAreIn() {
        int held = 0;
        for (int index = 0; index < 20; index++) {
            held = bin.append(ROOM, UUID.randomUUID(), message("m" + index, "U-kim", NOW), NOW, RULES);
        }

        assertThat(held).isEqualTo(20);
        assertThat(bin.claim(ROOM, NOW))
                .hasValueSatisfying(bundle -> assertThat(bundle.messages()).hasSize(20));
    }

    @Test
    void cutsTheBundleTenMinutesAfterItOpened() {
        for (int minute = 0; minute < 10; minute++) {
            Instant at = NOW.plus(Duration.ofMinutes(minute));
            bin.append(ROOM, UUID.randomUUID(), message("m" + minute, "U-kim", at), at, RULES);
        }

        assertThat(bin.dueRooms(NOW.plus(Duration.ofMinutes(10)).minusMillis(1), 10))
                .isEmpty();
        assertThat(bin.dueRooms(NOW.plus(Duration.ofMinutes(10)), 10)).containsExactly(ROOM);
    }

    /** 관문에서 떨어진 말도 최근 말이 되고, 통이 열릴 때 마지막 셋이 문맥으로 떠진다. */
    @Test
    void snapshotsTheLastThreeRecentMessagesIncludingRejectedOnesWhenTheBundleOpens() {
        for (int index = 1; index <= 4; index++) {
            bin.remember(ROOM, new RecentMessage("U-park", "떨어진 말 " + index, NOW.minusSeconds(60 - index)), RULES);
        }
        bin.append(ROOM, UUID.randomUUID(), message("m1", "U-kim", NOW), NOW, RULES);

        RoomBundle bundle = bin.claim(ROOM, NOW.plus(Duration.ofMinutes(3))).orElseThrow();

        assertThat(bundle.context()).extracting(RecentMessage::text).containsExactly("떨어진 말 2", "떨어진 말 3", "떨어진 말 4");
        assertThat(redis.getExpire(recentKey(), TimeUnit.HOURS))
                .as("최근 말은 하루만 든다")
                .isBetween(23L, 24L);
    }

    /** 서버 여럿이 같은 방을 동시에 집어도 묶음은 한 번만 나간다. */
    @Test
    void handsTheBundleToExactlyOneOfManyConcurrentClaimers() throws Exception {
        bin.append(ROOM, UUID.randomUUID(), message("m1", "U-kim", NOW), NOW, RULES);
        Instant due = NOW.plus(Duration.ofMinutes(3));

        List<Optional<RoomBundle>> claims = allAtOnce(8, () -> bin.claim(ROOM, due));

        assertThat(claims.stream().filter(Optional::isPresent).count()).isEqualTo(1);
    }

    /** 나눠 주던 서버가 죽으면 잠시 뒤 다른 서버가 이어받는다. 이어받는 쪽도 하나다. 끝을 알리면 사라진다. */
    @Test
    void handsAStalledBundleOverToExactlyOneServerAfterTheLease() throws Exception {
        bin.append(ROOM, UUID.randomUUID(), message("m1", "U-kim", NOW), NOW, RULES);
        Instant claimedAt = NOW.plus(Duration.ofMinutes(3));
        RoomBundle claimed = bin.claim(ROOM, claimedAt).orElseThrow();

        assertThat(bin.stalledClaims(claimedAt.minusSeconds(1), 10)).isEmpty();
        Instant later = claimedAt.plus(RULES.claimLease());
        assertThat(bin.stalledClaims(later.minus(RULES.claimLease()), 10)).containsExactly(claimed.id());

        List<Optional<RoomBundle>> taken =
                allAtOnce(8, () -> bin.reclaim(claimed.id(), later.minus(RULES.claimLease()), later));

        assertThat(taken.stream().filter(Optional::isPresent).count()).isEqualTo(1);
        assertThat(taken.stream()
                        .flatMap(Optional::stream)
                        .findFirst()
                        .orElseThrow()
                        .messages())
                .extracting(BundledMessage::externalMessageId)
                .containsExactly("m1");

        bin.complete(claimed.id());
        assertThat(bin.stalledClaims(later.plusSeconds(3600), 10)).isEmpty();
        assertThat(bin.reclaim(claimed.id(), later.plusSeconds(3600), later.plusSeconds(3600)))
                .isEmpty();
    }

    /** 내준 뒤에 온 말은 새 통에 든다 — 집는 것과 넣는 것이 겹쳐도 말을 잃지 않는다. */
    @Test
    void opensANewBundleForMessagesAfterAClaim() {
        bin.append(ROOM, UUID.randomUUID(), message("m1", "U-kim", NOW), NOW, RULES);
        Instant due = NOW.plus(Duration.ofMinutes(3));
        RoomBundle first = bin.claim(ROOM, due).orElseThrow();
        UUID secondId = UUID.randomUUID();

        bin.append(ROOM, secondId, message("m2", "U-kim", due), due, RULES);

        RoomBundle second = bin.claim(ROOM, due.plus(Duration.ofMinutes(3))).orElseThrow();
        assertThat(second.id()).isEqualTo(secondId).isNotEqualTo(first.id());
        assertThat(second.messages())
                .extracting(BundledMessage::externalMessageId)
                .containsExactly("m2");
        assertThat(second.context())
                .extracting(RecentMessage::text)
                .as("앞 묶음의 말이 다음 묶음의 문맥이 된다")
                .containsExactly("말 m1");
    }

    @Test
    void keepsTheContextUnderTheBundleIdForADay() {
        UUID bundleId = UUID.randomUUID();
        List<BundleContextMessage> context = List.of(new BundleContextMessage("B", "그럼 금요일?", NOW));

        bin.keepContext(bundleId, context, RULES);

        assertThat(bin.contextOf(bundleId)).isEqualTo(context);
        assertThat(bin.contextOf(UUID.randomUUID())).isEmpty();
        assertThat(redis.getExpire("omnime:integration:bundle:context:" + bundleId, TimeUnit.HOURS))
                .isBetween(23L, 24L);
    }

    /**
     * 남의 대화가 Redis에 평문으로 남지 않는다 — 글도 방 id도 쓴 사람의 id도. 키는 해시이고 값은 봉투다. 수명도 걸린다.
     */
    @Test
    void storesNeitherTextNorRoomNorAuthorInPlainText() {
        bin.remember(ROOM, new RecentMessage("U-secret-author", "비밀스러운 떨어진 말", NOW.minusSeconds(5)), RULES);
        bin.append(ROOM, UUID.randomUUID(), message("m1", "U-secret-author", NOW), NOW, RULES);

        List<String> keys = new ArrayList<>(redis.keys("omnime:integration:bundle:*"));
        StringBuilder everything = new StringBuilder(String.join("|", keys));
        for (String key : keys) {
            everything.append(dump(key));
        }

        assertThat(everything.toString())
                .doesNotContain("C-secret-room")
                .doesNotContain("U-secret-author")
                .doesNotContain("말 m1")
                .doesNotContain("비밀스러운");
        assertThat(redis.getExpire(openKey(), TimeUnit.MINUTES)).as("통의 수명").isBetween(59L, 60L);
    }

    private String dump(String key) {
        return switch (redis.type(key).code()) {
            case "hash" -> redis.opsForHash().entries(key).toString();
            case "list" -> String.valueOf(redis.opsForList().range(key, 0, -1));
            case "zset" -> String.valueOf(redis.opsForZSet().range(key, 0, -1));
            default -> String.valueOf(redis.opsForValue().get(key));
        };
    }

    private static String openKey() {
        return "omnime:integration:bundle:open:" + RedisRoomBundleBin.roomHash(ROOM);
    }

    private static String recentKey() {
        return "omnime:integration:bundle:recent:" + RedisRoomBundleBin.roomHash(ROOM);
    }

    private static <T> List<T> allAtOnce(int threads, Callable<T> work) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (int index = 0; index < threads; index++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return work.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static BundledMessage message(String id, String author, Instant postedAt) {
        return new BundledMessage(id, author, "말 " + id, postedAt, postedAt, 0.4f, CONNECTION, List.of(CONNECTION));
    }

    private static DataKey key() {
        byte[] raw = new byte[DataKey.KEY_LENGTH];
        new SecureRandom().nextBytes(raw);
        return DataKey.fromBase64(1, Base64.getEncoder().encodeToString(raw));
    }
}
