package com.jaeychoi.omnime.domain.integration.poll;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 읽기 상태와 보낼 상자를 한 곳에 둔 대역. 실제 저장소에서 둘이 한 트랜잭션으로 적히는 것처럼 여기서도
 * {@link #recordPoll}이 둘을 함께 바꾼다.
 *
 * <p>어느 방이 "고른 방"인지는 {@link #track}으로 직접 넣는다. 연동·방 표를 잇는 질의는 영속 계층 시험이
 * 고정한다.
 */
public final class InMemoryPolledRooms implements PolledRoomRepository, PolledMessageOutbox {

    public final Map<Key, State> states = new LinkedHashMap<>();
    public final Map<Key, Map<String, Seen>> seen = new HashMap<>();
    public final Map<UUID, PolledMessage> outbox = new LinkedHashMap<>();
    public int recordPollCalls;
    /** 채우면 다음 {@link #recordPoll} 한 번이 적지 않고 이것을 던진다 — 응답을 받고 적기 전에 죽은 경우. */
    public RuntimeException recordPollFailure;

    public record Key(UUID connectionId, String externalRoomId) {}

    public record Seen(String fingerprint, Instant seenAt) {}

    public static final class State {
        public final UUID userId;
        public final String providerKey;
        public Instant lastPolledAt;
        public Instant nextPollAt;
        public int failures;
        public Instant claimedUntil;

        State(UUID userId, String providerKey, Instant nextPollAt) {
            this.userId = userId;
            this.providerKey = providerKey;
            this.nextPollAt = nextPollAt;
        }
    }

    /** 사용자가 이 방을 골랐다. 차례는 곧바로다. */
    public State track(UUID connectionId, UUID userId, String providerKey, String externalRoomId) {
        return states.computeIfAbsent(
                new Key(connectionId, externalRoomId), key -> new State(userId, providerKey, Instant.EPOCH));
    }

    @Override
    public List<PollTarget> claimDue(Collection<String> providerKeys, Instant now, Instant claimedUntil, int limit) {
        List<Map.Entry<Key, State>> due = states.entrySet().stream()
                .filter(entry -> providerKeys.contains(entry.getValue().providerKey))
                .filter(entry -> !entry.getValue().nextPollAt.isAfter(now))
                .filter(entry -> entry.getValue().claimedUntil == null
                        || !entry.getValue().claimedUntil.isAfter(now))
                .sorted(Comparator.comparing(entry -> entry.getValue().nextPollAt))
                .limit(limit)
                .toList();
        List<PollTarget> claimed = new ArrayList<>();
        for (Map.Entry<Key, State> entry : due) {
            State state = entry.getValue();
            state.claimedUntil = claimedUntil;
            claimed.add(new PollTarget(
                    entry.getKey().connectionId(),
                    state.userId,
                    state.providerKey,
                    entry.getKey().externalRoomId(),
                    state.lastPolledAt,
                    state.failures));
        }
        return claimed;
    }

    @Override
    public Map<String, String> fingerprints(UUID connectionId, String externalRoomId) {
        Map<String, String> fingerprints = new HashMap<>();
        seen.getOrDefault(new Key(connectionId, externalRoomId), Map.of())
                .forEach((postId, value) -> fingerprints.put(postId, value.fingerprint()));
        return fingerprints;
    }

    @Override
    public void recordPoll(PollResult result) {
        recordPollCalls++;
        if (recordPollFailure != null) {
            RuntimeException failure = recordPollFailure;
            recordPollFailure = null;
            throw failure;
        }
        Key key = new Key(result.connectionId(), result.externalRoomId());
        State state = Objects.requireNonNull(states.get(key), "polled a room that is not tracked");
        state.lastPolledAt = result.polledAt();
        state.nextPollAt = result.nextPollAt();
        state.failures = 0;
        state.claimedUntil = null;
        Map<String, Seen> roomSeen = seen.computeIfAbsent(key, ignored -> new HashMap<>());
        result.fingerprints()
                .forEach((postId, fingerprint) -> roomSeen.put(postId, new Seen(fingerprint, result.polledAt())));
        for (PolledMessage message : result.fetched()) {
            boolean duplicate = outbox.values().stream()
                    .anyMatch(existing -> existing.connectionId().equals(message.connectionId())
                            && existing.externalMessageId().equals(message.externalMessageId()));
            if (!duplicate) {
                outbox.put(message.id(), message);
            }
        }
    }

    @Override
    public void recordFailure(UUID connectionId, String externalRoomId, int failures, Instant nextPollAt) {
        State state = states.get(new Key(connectionId, externalRoomId));
        state.failures = failures;
        state.nextPollAt = nextPollAt;
        state.claimedUntil = null;
    }

    @Override
    public void release(UUID connectionId, String externalRoomId) {
        states.get(new Key(connectionId, externalRoomId)).claimedUntil = null;
    }

    @Override
    public void retainOnly(UUID connectionId, Collection<String> externalRoomIds) {
        List<Key> gone = states.keySet().stream()
                .filter(key -> key.connectionId().equals(connectionId))
                .filter(key -> !externalRoomIds.contains(key.externalRoomId()))
                .toList();
        gone.forEach(key -> {
            states.remove(key);
            seen.remove(key);
        });
        outbox.values()
                .removeIf(message -> message.connectionId().equals(connectionId)
                        && !externalRoomIds.contains(message.externalRoomId()));
    }

    @Override
    public int forgetSeenBefore(Instant cutoff) {
        int[] removed = {0};
        seen.values().forEach(roomSeen -> roomSeen.values().removeIf(value -> {
            boolean old = value.seenAt().isBefore(cutoff);
            if (old) {
                removed[0]++;
            }
            return old;
        }));
        return removed[0];
    }

    @Override
    public List<PolledMessage> pending(int limit) {
        return outbox.values().stream()
                .sorted(Comparator.comparing(PolledMessage::fetchedAt))
                .limit(limit)
                .toList();
    }

    @Override
    public void delete(Collection<UUID> ids) {
        ids.forEach(outbox::remove);
    }
}
