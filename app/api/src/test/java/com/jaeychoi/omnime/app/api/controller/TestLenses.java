package com.jaeychoi.omnime.app.api.controller;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.moderation.block.InMemoryUserBlocks;

/** 컨트롤러 시험의 차단 가림. 기본은 차단이 하나도 없다. */
final class TestLenses {

    private TestLenses() {}

    static BlockLenses none() {
        return over(new InMemoryUserBlocks());
    }

    /** 이 표의 차단을 양쪽으로 본다(일정 쪽 포트와 같은 판정). */
    static BlockLenses over(InMemoryUserBlocks blocks) {
        return new BlockLenses(blocks, userId -> {
            Set<UUID> related = new HashSet<>();
            blocks.everything().stream()
                    .filter(block -> block.blockerId().equals(userId)
                            || block.blockedId().equals(userId))
                    .forEach(block ->
                            related.add(block.blockerId().equals(userId) ? block.blockedId() : block.blockerId()));
            return related;
        });
    }
}
