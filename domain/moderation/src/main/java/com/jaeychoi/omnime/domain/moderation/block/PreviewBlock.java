package com.jaeychoi.omnime.domain.moderation.block;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 차단 확인 시트가 보여 줄 것({@code GET /v1/me/blocks/preview}). 바꾸지 않는다. 확정 전인 것(신청 대기·진행 중 조율)은 싣지 않는다 —
 * 묻지 않고 빠진다(P2).
 */
@RequiredArgsConstructor
public class PreviewBlock {

    private final BlockSides sides;
    private final BlockPeople people;

    /**
     * @throws InvalidBlockException 나 자신이다(400)
     * @throws BlockTargetNotFoundException 없거나 탈퇴한 사람이다(404)
     */
    public BlockPreview preview(UUID me, UUID them) {
        if (me.equals(them)) {
            throw new InvalidBlockException(InvalidBlockException.Reason.SELF);
        }
        if (!people.exists(them)) {
            throw new BlockTargetNotFoundException(them);
        }
        return new BlockPreview(
                sides.teamsToKickFrom(me, them),
                sides.teamsToLeave(me, them),
                sides.upcomingSharedEvents(them, me),
                sides.upcomingSharedEvents(me, them));
    }
}
