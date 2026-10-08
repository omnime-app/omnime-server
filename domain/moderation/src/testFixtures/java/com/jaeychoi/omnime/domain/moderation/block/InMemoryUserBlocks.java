package com.jaeychoi.omnime.domain.moderation.block;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 차단 표의 메모리 대역. */
public final class InMemoryUserBlocks implements UserBlocks {

    private final List<UserBlock> rows = new ArrayList<>();

    @Override
    public synchronized UserBlock add(UserBlock block) {
        return find(block.blockerId(), block.blockedId()).orElseGet(() -> {
            rows.add(block);
            return block;
        });
    }

    @Override
    public synchronized boolean remove(UUID blockerId, UUID blockedId) {
        return rows.removeIf(
                row -> row.blockerId().equals(blockerId) && row.blockedId().equals(blockedId));
    }

    @Override
    public synchronized Optional<UserBlock> find(UUID blockerId, UUID blockedId) {
        return rows.stream()
                .filter(row ->
                        row.blockerId().equals(blockerId) && row.blockedId().equals(blockedId))
                .findFirst();
    }

    @Override
    public synchronized List<UserBlock> blockedBy(UUID blockerId) {
        return rows.stream()
                .filter(row -> row.blockerId().equals(blockerId))
                .sorted(Comparator.comparing(UserBlock::blockedAt).reversed())
                .toList();
    }

    public synchronized List<UserBlock> everything() {
        return List.copyOf(rows);
    }

    /** 어느 쪽으로든 차단이 있나. */
    public synchronized boolean between(UUID a, UUID b) {
        return find(a, b).isPresent() || find(b, a).isPresent();
    }
}
