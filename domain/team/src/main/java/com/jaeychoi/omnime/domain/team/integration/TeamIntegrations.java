package com.jaeychoi.omnime.domain.team.integration;

import java.util.UUID;

/**
 * 모임 수명이 모임에 붙은 메신저 연동에 알리는 창구(2026-10-05 연동 모임 서버 설계 11절). 연동은 {@code domain:integration}의 것이라
 * 이 모듈이 직접 볼 수 없다 — 연동 쪽 유스케이스로 채운 구현을 {@code app:api}가 꽂는다. {@code TeamSchedules}와 같은 자리다.
 *
 * <p>모두 <b>모임을 잠근 트랜잭션 안에서</b> 부른다. 받는 쪽은 DB만 바꾸고(해제 요청 적기), 제공자 쪽 해제는 커밋 뒤에 한다 —
 * 되돌아간 넘기기가 연동을 끊지 않는다.
 *
 * <p>모임 삭제·혼자 남은 모임장 나가기는 부르지 않는다. 모임이 삭제 대기가 되는 것만으로 연동은 멈춘다.
 *
 * @see com.jaeychoi.omnime.domain.team.schedule.TeamSchedules
 */
public interface TeamIntegrations {

    /** 아무것도 하지 않는다. 연동을 모르는 조립·시험에 쓴다. */
    TeamIntegrations NONE = new TeamIntegrations() {
        @Override
        public void ownerChanged(UUID teamId) {}

        @Override
        public void ended(UUID teamId) {}

        @Override
        public void restored(UUID teamId) {}

        @Override
        public void purged(UUID teamId) {}
    };

    /** 모임장을 넘겼다 — 그 모임의 연동은 해제된다. 새 모임장이 자기 계정으로 다시 붙인다(10/05 정함 Q5). */
    void ownerChanged(UUID teamId);

    /** 모임이 끝났다(보관이든 삭제 대기든) — 연동은 해제된다(10/05 정함). */
    void ended(UUID teamId);

    /** 삭제 대기에서 되살렸다 — 연동은 다시 읽되 멈춘 동안의 글은 가져오지 않는다. */
    void restored(UUID teamId);

    /** 모임을 완전히 지운다 — 연동은 해제된다. 모임 행을 지우기 전에 부른다. */
    void purged(UUID teamId);
}
