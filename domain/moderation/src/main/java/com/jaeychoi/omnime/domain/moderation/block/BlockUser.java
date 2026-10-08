package com.jaeychoi.omnime.domain.moderation.block;

import java.time.Clock;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

/**
 * 차단한다({@code POST /v1/me/blocks}). 한 트랜잭션에서 — 차단 줄을 넣고, 사용자가 고른 정리만 하고(내보내기·나가기·참석 취소·빼기),
 * 묻지 않는 정리를 조용히 한다(둘 사이의 기다리는 가입 신청·참여 요청·신청, 서로의 진행 중 일정 조율 응답). 상대에게는 어떤 알림도 가지
 * 않는다(P5·N1) — 내보내기·빼기는 알림을 내지 않는 길로 하고, 나머지는 발송이 차단 관계를 보고 거른다.
 *
 * <p>고른 것은 모두 확인 시트({@link PreviewBlock})에 있던 것이어야 한다 — 시트를 이 트랜잭션 안에서 다시 만들어 견준다. 하나라도 밖이면
 * 아무것도 하지 않고 400이다. 이미 차단한 사람이면 차단 줄은 그대로 두고 고른 정리만 한다.
 */
public class BlockUser {

    private final UserBlocks blocks;
    private final PreviewBlock previews;
    private final BlockSides sides;
    private final Clock clock;

    public BlockUser(UserBlocks blocks, BlockSides sides, BlockPeople people, Clock clock) {
        this.blocks = blocks;
        this.previews = new PreviewBlock(sides, people);
        this.sides = sides;
        this.clock = clock;
    }

    /**
     * @throws InvalidBlockException 나 자신이거나 고른 정리가 시트에 없던 것이다(400)
     * @throws BlockTargetNotFoundException 없거나 탈퇴한 사람이다(404)
     */
    @Transactional
    public UserBlock block(UUID me, UUID them, BlockChoices choices) {
        BlockPreview preview = previews.preview(me, them);
        if (!preview.allows(choices)) {
            throw new InvalidBlockException(InvalidBlockException.Reason.CHOICE_NOT_OFFERED);
        }
        UserBlock block = blocks.add(new UserBlock(me, them, clock.instant()));
        sides.partTeams(me, them, choices.kickFromTeamIds(), choices.leaveTeamIds());
        sides.partSchedules(me, them, choices.cancelAttendanceEventIds(), choices.removeFromEventIds());
        return block;
    }
}
