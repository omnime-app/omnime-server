package com.jaeychoi.omnime.domain.moderation.block;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 차단을 푼다({@code DELETE /v1/me/blocks/{userId}}). 앞으로의 일정·조율이 다시 서로 보인다. 차단할 때 빠졌던 참석·응답·신청·멤버
 * 자격은 되돌리지 않고(U1), 상대에게 알리지 않는다(U2). 차단하지 않은 사람이어도 성공이다.
 */
@RequiredArgsConstructor
public class UnblockUser {

    private final UserBlocks blocks;

    public void unblock(UUID me, UUID them) {
        blocks.remove(me, them);
    }
}
