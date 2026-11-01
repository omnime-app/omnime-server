package com.jaeychoi.omnime.domain.schedule.team.handover;

import java.time.Instant;
import java.util.UUID;

/**
 * 모임 일정의 주인을 바꾸는 곳(설계 6절 "주인 넘기기"). 일정 행을 잠근 트랜잭션 안에서 부른다.
 *
 * <p>넘겨받는 사람은 그 일정의 멤버였어야 한다 — 그 사람의 멤버 줄을 지우고 일정 주인을 그 사람으로 바꾸며, 그 사람이 멤버로 고른 알림을
 * 주인 알림으로 옮긴다. 마지막 수정·완료 기록·회차 예외는 일정에 딸려 그대로 남는다(회차 예외의 주인 칸은 새 주인으로). 넘긴 사람에게는
 * 멤버 줄을 만들지 않는다 — 그 사람은 일정에서 빠진다. 외부 캘린더 짝은 넘긴 사람의 기기 것이라 비운다. 넘어간 때({@code at})를
 * 모임 칸에 적어 앱이 "만든 사람이 모임을 나가서 ‘…’ 님이 관리해요"를 그린다 — 다시 넘어가면 그때로 바꾼다.
 */
@FunctionalInterface
public interface TeamScheduleOwners {

    /**
     * @param at 넘어간 때 — 수정 기록의 {@code HANDED_OVER} 줄(앱 목록에는 보이지 않는다, 재설계 PR-D)
     * @throws IllegalStateException 일정 주인이 {@code from}이 아니다 — 잠근 뒤 확인했으니 일어나지 않아야 한다
     */
    void handOver(UUID scheduleId, UUID from, UUID to, Instant at);
}
