package com.jaeychoi.omnime.domain.admin.team;

/**
 * 모임을 숨기고 풀 때 모임 바깥에서 따라 일어나는 일 — 일정을 캘린더에서 빼고 되돌리기, 모임장에게 알리기. 일정과 알림은 다른 모듈의 것이라
 * {@code app:api}가 채운다. 숨기기와 같은 트랜잭션에서 부르고, 알림은 커밋된 뒤에 보낸다.
 */
public interface TeamModerationEffects {

    /** 모임 일정을 모두에게서 빼고, 모임장에게 "운영 정책에 따라 모임이 가려졌어요."를 보낸다. */
    void hidden(HiddenTeam team);

    /** 모임 일정을 다시 보인다 — 삭제 대기 중인 모임이면 그대로 둔다. 알리지 않는다. */
    void unhidden(HiddenTeam team);
}
