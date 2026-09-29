package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.message.bundle.BundleContextMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.BundledMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.RecentMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundle;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleBin;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleKey;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleRules;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 방 묶음 통을 Redis에 둔다. 키는 다섯 종류다.
 *
 * <ul>
 *   <li>{@code bundle:open:<방 해시>} — 열린 통(HASH). {@code id}·{@code where}(제공자·방)·{@code openedAt}·{@code context}(열릴 때 뜬
 *       앞 말)·{@code count}·{@code m:1…m:n}(넣은 말)
 *   <li>{@code bundle:recent:<방 해시>} — 방의 최근 말(LIST, 마지막 몇 개). 관문에서 떨어진 말도 든다
 *   <li>{@code bundle:due} — 읽을 때(ZSET, 점수는 에포크 밀리초, 멤버는 방 해시)
 *   <li>{@code bundle:claimed:<묶음 id>} — 내준 묶음(HASH, 열린 통을 이름만 바꾼 것)과 {@code bundle:claims}(ZSET, 내준 때)
 *   <li>{@code bundle:context:<묶음 id>} — 나눠 줄 때 남긴 문맥(STRING)
 * </ul>
 *
 * <p><b>원자성은 Lua 한 번이 맡는다.</b> 통에 넣기(열기·문맥 뜨기·넣기·최근 말·읽을 때 적기)가 한 걸음이라 동시에 넣는 둘이 서로의
 * 말을 잃지 않는다. 내주기는 "때가 됐나 보기 → 통 이름 바꾸기({@code RENAME}) → 읽을 때에서 빼기 → 내준 목록에 적기"가 한 걸음이라
 * 서버 여럿이 같은 방을 동시에 집어도 받는 쪽은 하나다. 이름을 바꾼 순간부터 그 방의 다음 말은 새 통에 든다. 멈춘 묶음을 이어받는
 * 것도 "아직 멈춰 있나 보기 → 내준 때 새로 적기"가 한 걸음이다.
 *
 * <p><b>좌표도 글도 그대로 적지 않는다.</b> 키는 (제공자, 방)의 SHA-256이고({@link HashedRedisKey}), 값에 든 글·방·시각은 전부
 * {@link DataCipher}로 잠근 봉투다 — 방의 최근 말은 관문에서 떨어진 남의 대화이고 하루를 산다. 말한 사람은 제공자의 사용자 id가 아니라
 * 그 SHA-256으로 든다. 같은 사람인지만 견주면 되고 누구인지는 필요 없다.
 *
 * <p>내줄 것이 없을 때 스크립트는 빈 목록을 돌려준다. {@code false}(nil)는 목록 결과로 읽히면 원소 하나짜리 {@code [null]}이
 * 되어 "무언가 받았다"로 보인다.
 *
 * <p>수명이 곧 정책이다. 열린 통은 말이 들어올 때마다 {@code retention}을 다시 걸고 내준 묶음은 그 수명을 이어 간다. 최근 말과 문맥은 {@code contextRetention}이 지나면 스스로
 * 사라진다. 읽을 때·내준 목록(ZSET)의 멤버는 수명이 없으므로 통이 이미 사라진 멤버는 집으러 갔을 때 지운다.
 */
final class RedisRoomBundleBin implements RoomBundleBin {

    private static final String PREFIX = "omnime:integration:bundle:";
    private static final String OPEN_PREFIX = PREFIX + "open:";
    private static final String RECENT_PREFIX = PREFIX + "recent:";
    private static final String CLAIMED_PREFIX = PREFIX + "claimed:";
    private static final String CONTEXT_PREFIX = PREFIX + "context:";
    private static final String DUE = PREFIX + "due";
    private static final String CLAIMS = PREFIX + "claims";
    private static final String MESSAGE_FIELD = "m:";

    private static final TypeReference<List<String>> SEALED_LIST = new TypeReference<>() {};
    private static final TypeReference<List<StoredContext>> CONTEXT_LIST = new TypeReference<>() {};

    /**
     * 통에 말 하나를 넣는다. 비어 있으면 열면서 그 순간의 최근 말을 문맥으로 뜬다(봉투 글자라 따옴표로 감싸 JSON 배열로 잇는다 —
     * Base64에는 따옴표가 나오지 않는다). 읽을 때는 조용해질 때와 너무 길어질 때 중 이른 쪽이고, 가득 찼으면 지금이다.
     *
     * <p>KEYS: 통, 최근 말, 읽을 때. ARGV: 지금, quiet, maxAge, maxMessages, 새 묶음 id, 봉한 좌표, 봉한 말, 봉한 최근 말, 최근 말 수,
     * 최근 말 수명, 통 수명, 방 해시.
     */
    private static final RedisScript<Long> APPEND = new DefaultRedisScript<>(
            """
            local now = tonumber(ARGV[1])
            if redis.call('EXISTS', KEYS[1]) == 0 then
              local ring = redis.call('LRANGE', KEYS[2], 0, -1)
              local context = '[]'
              if #ring > 0 then
                context = '["' .. table.concat(ring, '","') .. '"]'
              end
              redis.call('HSET', KEYS[1], 'id', ARGV[5], 'where', ARGV[6], 'openedAt', ARGV[1], 'context', context)
            end
            local count = redis.call('HINCRBY', KEYS[1], 'count', 1)
            redis.call('HSET', KEYS[1], 'm:' .. count, ARGV[7])
            redis.call('PEXPIRE', KEYS[1], ARGV[11])
            local keep = tonumber(ARGV[9])
            if keep > 0 then
              redis.call('RPUSH', KEYS[2], ARGV[8])
              redis.call('LTRIM', KEYS[2], -keep, -1)
              redis.call('PEXPIRE', KEYS[2], ARGV[10])
            end
            local openedAt = tonumber(redis.call('HGET', KEYS[1], 'openedAt'))
            local due = math.min(now + tonumber(ARGV[2]), openedAt + tonumber(ARGV[3]))
            if count >= tonumber(ARGV[4]) then
              due = now
            end
            redis.call('ZADD', KEYS[3], due, ARGV[12])
            return count
            """,
            Long.class);

    /** KEYS: 최근 말. ARGV: 봉한 최근 말, 최근 말 수, 수명. */
    private static final RedisScript<Long> REMEMBER = new DefaultRedisScript<>(
            """
            local keep = tonumber(ARGV[2])
            if keep <= 0 then
              return 0
            end
            redis.call('RPUSH', KEYS[1], ARGV[1])
            redis.call('LTRIM', KEYS[1], -keep, -1)
            redis.call('PEXPIRE', KEYS[1], ARGV[3])
            return 1
            """,
            Long.class);

    /**
     * 때가 된 통을 내준다. 때가 아니면(그사이 남이 집어 새 통이 열렸다) 아무것도 하지 않는다. 통이 수명으로 사라졌으면 읽을 때의 멤버만
     * 지운다.
     *
     * <p>{@code RENAME}은 수명을 그대로 옮긴다. 통의 수명은 말이 들어올 때마다 {@code retention}으로 다시 걸리므로, 내준 묶음에는
     * 적어도 {@code retention - quiet}이 남는다 — 멈춘 묶음을 이어받을 시간({@code claimLease})보다 넉넉하다(규칙이 그렇게 강제한다).
     *
     * <p>KEYS: 통, 읽을 때, 내준 목록. ARGV: 지금, 방 해시, 내준 묶음 키 접두사.
     */
    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> CLAIM = new DefaultRedisScript<>(
            """
            if redis.call('EXISTS', KEYS[1]) == 0 then
              redis.call('ZREM', KEYS[2], ARGV[2])
              return {}
            end
            local due = redis.call('ZSCORE', KEYS[2], ARGV[2])
            if due and tonumber(due) > tonumber(ARGV[1]) then
              return {}
            end
            local id = redis.call('HGET', KEYS[1], 'id')
            local claimed = ARGV[3] .. id
            redis.call('RENAME', KEYS[1], claimed)
            redis.call('ZREM', KEYS[2], ARGV[2])
            redis.call('ZADD', KEYS[3], ARGV[1], id)
            return redis.call('HGETALL', claimed)
            """,
            List.class);

    /**
     * 이어받는 것은 내준 때만 새로 적는다. 수명은 늘리지 않는다 — 몇 번을 이어받아도 {@code retention}이 지나면 묶음은 사라진다.
     * 나눠 주기가 그만큼 계속 실패했다는 뜻이고, 그 앞에서 끝없이 붙들고 있지 않는다.
     *
     * <p>KEYS: 내준 묶음, 내준 목록. ARGV: 묶음 id, 이보다 전에 내준 것만, 지금.
     */
    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> RECLAIM = new DefaultRedisScript<>(
            """
            local claimedAt = redis.call('ZSCORE', KEYS[2], ARGV[1])
            if not claimedAt or tonumber(claimedAt) > tonumber(ARGV[2]) then
              return {}
            end
            if redis.call('EXISTS', KEYS[1]) == 0 then
              redis.call('ZREM', KEYS[2], ARGV[1])
              return {}
            end
            redis.call('ZADD', KEYS[2], ARGV[3], ARGV[1])
            return redis.call('HGETALL', KEYS[1])
            """,
            List.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final DataCipher cipher;

    RedisRoomBundleBin(StringRedisTemplate redis, ObjectMapper objectMapper, DataCipher cipher) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.cipher = cipher;
    }

    /** 통 안의 말 하나. 도메인 record를 그대로 쓰지 않는 이유는 {@link ScreeningCandidatePayload}와 같다. */
    private record StoredMessage(
            String externalMessageId,
            String speakerKey,
            String text,
            String occurredAt,
            String receivedAt,
            Float relevanceScore,
            String fetchedByConnectionId,
            List<String> recipientConnectionIds) {}

    private record StoredRecent(String speakerKey, String text, String occurredAt) {}

    private record StoredWhere(String providerKey, String externalRoomId) {}

    private record StoredContext(String speaker, String text, String occurredAt) {}

    @Override
    public int append(
            RoomBundleKey room, UUID newBundleId, BundledMessage message, Instant now, RoomBundleRules rules) {
        String member = roomHash(room);
        Long held = redis.execute(
                APPEND,
                List.of(OPEN_PREFIX + member, RECENT_PREFIX + member, DUE),
                millis(now),
                millis(rules.quiet()),
                millis(rules.maxAge()),
                String.valueOf(rules.maxMessages()),
                newBundleId.toString(),
                seal(new StoredWhere(room.providerKey(), room.externalRoomId())),
                seal(stored(message)),
                seal(stored(message.asRecent())),
                String.valueOf(rules.contextMessages()),
                millis(rules.contextRetention()),
                millis(rules.retention()),
                member);
        if (held == null) {
            throw new IllegalStateException("room bundle append returned no count");
        }
        return Math.toIntExact(held);
    }

    @Override
    public void remember(RoomBundleKey room, RecentMessage message, RoomBundleRules rules) {
        redis.execute(
                REMEMBER,
                List.of(RECENT_PREFIX + roomHash(room)),
                seal(stored(message)),
                String.valueOf(rules.contextMessages()),
                millis(rules.contextRetention()));
    }

    @Override
    public List<RoomBundleKey> dueRooms(Instant now, int limit) {
        var members = redis.opsForZSet().rangeByScore(DUE, Double.NEGATIVE_INFINITY, now.toEpochMilli(), 0, limit);
        if (members == null) {
            return List.of();
        }
        List<RoomBundleKey> due = new ArrayList<>();
        for (String member : members) {
            Object where = redis.opsForHash().get(OPEN_PREFIX + member, "where");
            if (where == null) {
                // 통이 수명으로 사라졌거나 그사이 남이 집었다. 집으러 갈 것이 없다.
                redis.opsForZSet().remove(DUE, member);
                continue;
            }
            StoredWhere room = open(where.toString(), StoredWhere.class);
            due.add(new RoomBundleKey(room.providerKey(), room.externalRoomId()));
        }
        return due;
    }

    @Override
    public Optional<RoomBundle> claim(RoomBundleKey room, Instant now) {
        String member = roomHash(room);
        List<?> fields =
                redis.execute(CLAIM, List.of(OPEN_PREFIX + member, DUE, CLAIMS), millis(now), member, CLAIMED_PREFIX);
        return Optional.ofNullable(fields).filter(list -> !list.isEmpty()).map(this::bundleOf);
    }

    @Override
    public List<UUID> stalledClaims(Instant claimedBefore, int limit) {
        var members = redis.opsForZSet()
                .rangeByScore(CLAIMS, Double.NEGATIVE_INFINITY, claimedBefore.toEpochMilli(), 0, limit);
        return members == null
                ? List.of()
                : members.stream().map(UUID::fromString).toList();
    }

    @Override
    public Optional<RoomBundle> reclaim(UUID bundleId, Instant claimedBefore, Instant now) {
        List<?> fields = redis.execute(
                RECLAIM,
                List.of(CLAIMED_PREFIX + bundleId, CLAIMS),
                bundleId.toString(),
                millis(claimedBefore),
                millis(now));
        return Optional.ofNullable(fields).filter(list -> !list.isEmpty()).map(this::bundleOf);
    }

    @Override
    public void complete(UUID bundleId) {
        redis.delete(CLAIMED_PREFIX + bundleId);
        redis.opsForZSet().remove(CLAIMS, bundleId.toString());
    }

    @Override
    public void keepContext(UUID bundleId, List<BundleContextMessage> context, RoomBundleRules rules) {
        List<StoredContext> stored = context.stream()
                .map(each -> new StoredContext(
                        each.speaker(), each.text(), each.occurredAt().toString()))
                .toList();
        redis.opsForValue().set(CONTEXT_PREFIX + bundleId, seal(stored), rules.contextRetention());
    }

    @Override
    public List<BundleContextMessage> contextOf(UUID bundleId) {
        String envelope = redis.opsForValue().get(CONTEXT_PREFIX + bundleId);
        if (envelope == null) {
            return List.of();
        }
        return open(envelope, CONTEXT_LIST).stream()
                .map(each -> new BundleContextMessage(each.speaker(), each.text(), Instant.parse(each.occurredAt())))
                .toList();
    }

    private RoomBundle bundleOf(List<?> flat) {
        Map<String, String> fields = new HashMap<>();
        for (int index = 0; index + 1 < flat.size(); index += 2) {
            fields.put(flat.get(index).toString(), flat.get(index + 1).toString());
        }
        StoredWhere where = open(fields.get("where"), StoredWhere.class);
        int count = Integer.parseInt(fields.get("count"));
        List<BundledMessage> messages = new ArrayList<>();
        for (int index = 1; index <= count; index++) {
            messages.add(messageOf(open(fields.get(MESSAGE_FIELD + index), StoredMessage.class)));
        }
        List<RecentMessage> context = read(fields.get("context"), SEALED_LIST).stream()
                .map(envelope -> recentOf(open(envelope, StoredRecent.class)))
                .toList();
        return new RoomBundle(
                UUID.fromString(fields.get("id")),
                new RoomBundleKey(where.providerKey(), where.externalRoomId()),
                Instant.ofEpochMilli(Long.parseLong(fields.get("openedAt"))),
                messages,
                context);
    }

    private static StoredMessage stored(BundledMessage message) {
        return new StoredMessage(
                message.externalMessageId(),
                speakerHash(message.speakerKey()),
                message.text(),
                message.occurredAt().toString(),
                message.receivedAt().toString(),
                message.relevanceScore(),
                message.fetchedByConnectionId().toString(),
                message.recipientConnectionIds().stream().map(UUID::toString).toList());
    }

    private static StoredRecent stored(RecentMessage message) {
        return new StoredRecent(
                speakerHash(message.speakerKey()),
                message.text(),
                message.occurredAt().toString());
    }

    private static BundledMessage messageOf(StoredMessage stored) {
        return new BundledMessage(
                stored.externalMessageId(),
                stored.speakerKey(),
                stored.text(),
                Instant.parse(stored.occurredAt()),
                Instant.parse(stored.receivedAt()),
                stored.relevanceScore(),
                UUID.fromString(stored.fetchedByConnectionId()),
                stored.recipientConnectionIds().stream().map(UUID::fromString).toList());
    }

    private static RecentMessage recentOf(StoredRecent stored) {
        return new RecentMessage(stored.speakerKey(), stored.text(), Instant.parse(stored.occurredAt()));
    }

    /**
     * 말한 사람의 열쇠 — 제공자 사용자 id의 SHA-256. 이미 이 저장소에서 꺼낸 값(해시)은 다시 들어오지 않는다: 통에서 꺼낸 말은 나눠
     * 주기에만 쓰이고 다시 넣지 않는다. 모르는 사람은 비운 채로 둔다 — 모르는 사람끼리는 한 사람이다.
     */
    private static String speakerHash(String externalAuthorId) {
        return externalAuthorId == null ? null : new HashedRedisKey("", List.of(externalAuthorId)).value();
    }

    static String roomHash(RoomBundleKey room) {
        return new HashedRedisKey("", List.of(room.providerKey(), room.externalRoomId())).value();
    }

    private String seal(Object value) {
        try {
            return Base64.getEncoder().encodeToString(cipher.seal(objectMapper.writeValueAsString(value)));
        } catch (JsonProcessingException unwritable) {
            throw new IllegalStateException("room bundle entry could not be serialized", unwritable);
        }
    }

    private <T> T open(String envelope, Class<T> type) {
        try {
            return objectMapper.readValue(cipher.open(Base64.getDecoder().decode(envelope)), type);
        } catch (JsonProcessingException unreadable) {
            throw new IllegalStateException("room bundle entry could not be read", unreadable);
        }
    }

    private <T> T open(String envelope, TypeReference<T> type) {
        try {
            return objectMapper.readValue(cipher.open(Base64.getDecoder().decode(envelope)), type);
        } catch (JsonProcessingException unreadable) {
            throw new IllegalStateException("room bundle entry could not be read", unreadable);
        }
    }

    private <T> T read(String json, TypeReference<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException unreadable) {
            throw new IllegalStateException("room bundle context could not be read", unreadable);
        }
    }

    private static String millis(Instant instant) {
        return String.valueOf(instant.toEpochMilli());
    }

    private static String millis(Duration duration) {
        return String.valueOf(duration.toMillis());
    }
}
