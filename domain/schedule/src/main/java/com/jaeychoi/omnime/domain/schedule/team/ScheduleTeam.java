package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.util.UUID;

/**
 * 모임 일정의 모임 쪽 사실 — {@code schedules}의 모임 칸 넷과 그 일정의 주인. {@code Schedule}에 싣지 않고 옆에서 읽는다: 일정
 * 모델은 만들고 고치는 자리가 많아 칸을 더하면 그 전부가 모임 칸을 옮겨 적어야 하고, 하나라도 빠뜨리면 고치기가 모임 칸을 지운다.
 * 모임 칸은 만들기·숨기기·주인 넘기기만 바꾸므로 따로 두는 편이 안전하다.
 *
 * @param ownerId 일정 주인({@code schedules.user_id}) — 만든 사람 또는 넘겨받은 관리자
 * @param hiddenAt 모임이 삭제 대기에 들어간 때. 있으면 모두에게 보이지 않는다
 * @param categoryType 이 일정의 성격 — 모임 일정에는 개인 종류가 없어 일정에 바로 적는다
 * @param handedOverAt 만든 사람이 모임을 떠나 주인이 넘어간 때(다시 넘어가면 그때). 비어 있으면 만든 사람이 그대로 주인이다
 */
public record ScheduleTeam(
        UUID scheduleId,
        UUID ownerId,
        UUID teamId,
        TeamAudience audience,
        boolean applyOpen,
        Instant hiddenAt,
        TeamCategoryType categoryType,
        Instant handedOverAt) {

    public ScheduleTeam {
        categoryType = categoryType == null ? TeamCategoryType.PLAIN : categoryType;
        // 멤버 모두에게 보낸 일정은 늘 신청을 받는다 — DB의 CHECK와 같은 규칙이다.
        if (audience == TeamAudience.ALL && !applyOpen) {
            throw new IllegalArgumentException("a schedule for the whole team always accepts applications");
        }
    }

    /** 성격을 모르는 자리(시험·성격 전의 기록) — 일정이다. */
    public ScheduleTeam(
            UUID scheduleId, UUID ownerId, UUID teamId, TeamAudience audience, boolean applyOpen, Instant hiddenAt) {
        this(scheduleId, ownerId, teamId, audience, applyOpen, hiddenAt, TeamCategoryType.PLAIN, null);
    }

    /** 참여 신청을 받는가. 기념일은 멤버 모두가 이미 참여자라 신청을 쓰지 않는다. */
    public boolean acceptsApplications() {
        return applyOpen && !categoryType.includesWholeTeam();
    }

    public boolean isHidden() {
        return hiddenAt != null;
    }

    /** 만든 사람이 떠나 주인이 넘어갔는가 — 앱의 "만든 사람이 모임을 나가서 ‘…’ 님이 관리해요". */
    public boolean handedOver() {
        return handedOverAt != null;
    }

    /** 주인이 {@code to}에게 넘어간 뒤의 모임 칸. */
    public ScheduleTeam handedOverTo(UUID to, Instant at) {
        return new ScheduleTeam(scheduleId, to, teamId, audience, applyOpen, hiddenAt, categoryType, at);
    }
}
