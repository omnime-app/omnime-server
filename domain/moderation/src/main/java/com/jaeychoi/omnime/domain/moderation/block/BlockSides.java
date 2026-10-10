package com.jaeychoi.omnime.domain.moderation.block;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 차단이 모임·일정 쪽에 묻고 시키는 창구. 모임과 일정은 다른 모듈의 것이라 {@code app:api}가 그쪽 유스케이스로 채운다. 시키는 쪽은
 * {@link BlockUser}의 트랜잭션 안에서 부른다 — 차단 줄과 함께 커밋되거나 함께 되돌아간다.
 */
public interface BlockSides {

    /** 내가 모임장이고 상대가 멤버인 모임(M1). 끝났거나 진행 중인 모임만 — 삭제 대기는 빠진다. */
    List<BlockedTeam> teamsToKickFrom(UUID me, UUID them);

    /** 상대가 모임장이고 내가 멤버인 모임(M2). */
    List<BlockedTeam> teamsToLeave(UUID me, UUID them);

    /** {@code owner}가 만들고 {@code member}가 참석 확정한 앞으로의 일정(모임 일정·공유 일정), 다음 회차가 이른 차례. */
    List<SharedEvent> upcomingSharedEvents(UUID owner, UUID member);

    /**
     * 모임 쪽 정리 — 고른 모임에서 상대를 내보내고(알림 없음), 고른 모임에서 나가고, 둘 사이의 기다리는 가입 신청을 조용히 지운다
     * (M4, 양쪽 방향).
     */
    void partTeams(UUID me, UUID them, Set<UUID> kickFromTeamIds, Set<UUID> leaveTeamIds);

    /**
     * 일정 쪽 정리 — 고른 상대 일정에서 내 참석을 취소하고, 고른 내 일정에서 상대를 빼고(알림 없음), 둘 사이의 기다리는 참여 요청·신청을
     * 조용히 닫고(S1′·S2′), 둘 중 누가 만든 진행 중 일정 조율에서 서로의 응답을 뺀다(T1·T2).
     */
    void partSchedules(UUID me, UUID them, Set<UUID> cancelAttendanceEventIds, Set<UUID> removeFromEventIds);
}
