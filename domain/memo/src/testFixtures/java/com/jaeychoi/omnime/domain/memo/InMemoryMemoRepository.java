package com.jaeychoi.omnime.domain.memo;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 테스트 전용 인메모리 구현. 차례는 Postgres와 같게 {@code writtenAt DESC, id DESC}이고 id는 무부호 바이트 비교다
 * ({@link UuidV7#compare}).
 */
public final class InMemoryMemoRepository implements MemoRepository {

    /** 쓴 시각이 늦은 것이 먼저. 같은 시각이면 id가 큰 것이 먼저다. */
    private static final Comparator<Memo> NEWEST_FIRST = Comparator.comparing(Memo::writtenAt)
            .thenComparing(Memo::id, UuidV7::compare)
            .reversed();

    private final Map<UUID, Memo> stored = new ConcurrentHashMap<>();

    @Override
    public synchronized Optional<Memo> saveIfWithinLimit(Memo memo, int limit) {
        if (countByUserId(memo.userId()) >= limit) {
            return Optional.empty();
        }
        stored.put(memo.id(), memo);
        return Optional.of(memo);
    }

    @Override
    public Optional<Memo> findByIdAndUserId(UUID id, UUID userId) {
        return Optional.ofNullable(stored.get(id)).filter(memo -> memo.userId().equals(userId));
    }

    @Override
    public synchronized Optional<Memo> update(UUID id, UUID userId, String text, Instant writtenAt) {
        return findByIdAndUserId(id, userId).map(memo -> {
            Memo edited = new Memo(memo.id(), memo.userId(), text, writtenAt);
            stored.put(id, edited);
            return edited;
        });
    }

    @Override
    public synchronized boolean deleteByIdAndUserId(UUID id, UUID userId) {
        return findByIdAndUserId(id, userId)
                .map(memo -> stored.remove(id) != null)
                .orElse(false);
    }

    @Override
    public synchronized int deleteAllByIdsAndUserId(List<UUID> ids, UUID userId) {
        return (int) ids.stream().filter(id -> deleteByIdAndUserId(id, userId)).count();
    }

    @Override
    public List<Memo> findAllByIdsAndUserId(List<UUID> ids, UUID userId) {
        return ids.stream()
                .map(id -> findByIdAndUserId(id, userId))
                .flatMap(Optional::stream)
                .toList();
    }

    @Override
    public synchronized Optional<List<Memo>> takeAll(List<UUID> ids, UUID userId) {
        List<Memo> found = findAllByIdsAndUserId(ids, userId);
        if (found.size() != ids.size()) {
            return Optional.empty();
        }
        found.forEach(memo -> stored.remove(memo.id()));
        return Optional.of(found);
    }

    @Override
    public List<Memo> findPage(UUID userId, MemoCursor after, int limit) {
        return stored.values().stream()
                .filter(memo -> memo.userId().equals(userId))
                .filter(memo -> after == null || isAfter(memo, after))
                .sorted(NEWEST_FIRST)
                .limit(limit)
                .toList();
    }

    @Override
    public long countByUserId(UUID userId) {
        return stored.values().stream()
                .filter(memo -> memo.userId().equals(userId))
                .count();
    }

    /** 한도를 거치지 않고 심는다. 한도보다 많이 가진 사람(구독이 끝난 사람)을 만들 때 쓴다. */
    public Memo put(Memo memo) {
        stored.put(memo.id(), memo);
        return memo;
    }

    private static boolean isAfter(Memo memo, MemoCursor cursor) {
        int byTime = memo.writtenAt().compareTo(cursor.writtenAt());
        return byTime < 0 || (byTime == 0 && UuidV7.compare(memo.id(), cursor.id()) < 0);
    }
}
