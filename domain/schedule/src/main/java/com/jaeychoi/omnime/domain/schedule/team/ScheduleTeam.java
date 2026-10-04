package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.util.UUID;

/**
 * 모임 일정의 모임 쪽 사실 — {@code schedules}의 모임 칸 넷과 그 일정의 주인. {@code Schedule}에 싣지 않고 옆에서 읽는다: 일정
 * 모델은 만들고 고치는 자리가 많아 칸을 더하면 그 전부가 모임 칸을 옮겨 적어야 하고, 하나라도 빠뜨리면 고치기가 모임 칸을 지운다.
 * 모임 칸은 만들기·숨기기만 바꾸므로 따로 두는 편이 안전하다.
 *
 * @param ownerId 일정 주인({@code schedules.user_id}) — 만든 사람 또는 넘겨받은 관리자
 * @param hiddenAt 모임이 삭제 대기에 들어간 때. 있으면 모두에게 보이지 않는다
 */
public record ScheduleTeam(
        UUID scheduleId, UUID ownerId, UUID teamId, TeamAudience audience, boolean applyOpen, Instant hiddenAt) {

    public ScheduleTeam {
        // 팀원 모두에게 보낸 일정은 늘 신청을 받는다 — DB의 CHECK와 같은 규칙이다.
        if (audience == TeamAudience.ALL && !applyOpen) {
            throw new IllegalArgumentException("a schedule for the whole team always accepts applications");
        }
    }

    public boolean isHidden() {
        return hiddenAt != null;
    }
}
