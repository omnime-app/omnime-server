package com.jaeychoi.omnime.app.api.controller;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.moderation.block.UserBlock;
import com.jaeychoi.omnime.domain.moderation.block.UserBlocks;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;

import lombok.RequiredArgsConstructor;

/**
 * 요청한 사람의 {@link PeopleLens}를 만든다 — 차단 표를 두 번(내가 차단한 사람, 어느 쪽이든) 읽는다. 사람 줄을 그리는 응답마다 한 번 부른다.
 * 가리는 일은 서버가 한다 — 앱은 받은 줄을 그리기만 하고, 그래야 위젯·알림까지 한 번에 맞는다.
 */
@Component
@RequiredArgsConstructor
class BlockLenses {

    private final UserBlocks blocks;
    private final BlockedPeople related;

    PeopleLens of(UUID viewer) {
        Set<UUID> mine =
                blocks.blockedBy(viewer).stream().map(UserBlock::blockedId).collect(Collectors.toSet());
        Set<UUID> hidden = new HashSet<>(related.of(viewer));
        hidden.addAll(mine);
        return new PeopleLens(mine, hidden);
    }
}
