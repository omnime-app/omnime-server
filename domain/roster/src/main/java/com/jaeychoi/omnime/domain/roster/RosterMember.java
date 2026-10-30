package com.jaeychoi.omnime.domain.roster;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 근무할 멤버 한 사람. "누가 무엇을 할 수 있다"는 근무 규칙이 아니라 여기 있다 — 멤버는 근무표마다 다를 수 있다.
 *
 * @param positionIds 할 수 있는 포지션. 포지션 없는 근무 규칙이면 비어 있다
 * @param weeklyMaxDays 이 사람만의 한 주 최대 근무 일수. 비면 근무 조건 그대로
 * @param leftAt 모임을 떠난 때(화면 6절 "멤버가 모임을 나감"), 또는 게시된 근무표에서 모임장이 뺀 때. 있으면 줄은 빠진 줄로 남고 지난 칸만
 *     남는다 — 근무할 멤버로 세지 않고(상한·사전 점검·칸 후보·알림·보기) 다시 넣으면 비워진다
 * @param leftReason 왜 빠진 줄인가 — {@code leftAt}이 있을 때만 있다. 모임을 떠났으면 "탈퇴한 멤버"(이름 없음), 모임장이 뺐으면 이름과
 *     "근무표에서 빠짐"
 */
public record RosterMember(
        UUID userId,
        List<String> positionIds,
        Integer weeklyMaxDays,
        MemberJoin joined,
        Instant leftAt,
        LeftReason leftReason) {

    public static final int MAX_WEEKLY_DAYS = 7;

    public RosterMember {
        positionIds = List.copyOf(positionIds == null ? List.of() : positionIds);
        if ((leftAt == null) != (leftReason == null)) {
            throw new IllegalArgumentException("a left row needs a reason and only a left row has one");
        }
    }

    /** 지금 근무하는 멤버. */
    public RosterMember(UUID userId, List<String> positionIds, Integer weeklyMaxDays, MemberJoin joined) {
        this(userId, positionIds, weeklyMaxDays, joined, null, null);
    }

    /** 빠진 줄인가 — 모임을 떠났거나 게시된 근무표에서 모임장이 뺐다. */
    public boolean left() {
        return leftAt != null;
    }

    /** 게시된 근무표에서 모임장이 뺀 줄인가 — 모임에는 그대로다. */
    public boolean removed() {
        return leftReason == LeftReason.REMOVED;
    }

    /** 이 포지션을 할 수 있나. 포지션 없는 근무 규칙의 칸({@code null})은 누구나 할 수 있다. */
    public boolean canDo(String positionId) {
        return positionId == null || positionIds.contains(positionId);
    }
}
