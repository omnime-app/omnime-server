package com.jaeychoi.omnime.domain.moderation.block;

import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 설정 › 차단한 사용자. 내가 차단한 사람만이다 — 나를 차단한 사람은 알려 주지 않는다(P5). 최근에 차단한 차례. */
@RequiredArgsConstructor
public class ListBlockedUsers {

    private final UserBlocks blocks;

    public List<UserBlock> list(UUID me) {
        return blocks.blockedBy(me);
    }
}
