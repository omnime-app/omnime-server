package com.jaeychoi.omnime.domain.integration.team;

import java.util.UUID;

/**
 * 연동 화면이 보는 모임 하나. 이름은 사용자가 쓴 글이라 로그에 남기지 않는다.
 *
 * @param ownerId 지금 모임장 — 연동은 모임장만 관리한다
 */
public record IntegrationTeam(UUID id, String name, String color, IntegrationTeamStatus status, UUID ownerId) {

    /** 삭제 대기라 대화를 읽지 않는다. 되살리면 다시 읽는다. */
    public boolean paused() {
        return status == IntegrationTeamStatus.PENDING_DELETE;
    }

    /** 끝난 모임에는 연동이 없다(끝날 때 해제된다). */
    public boolean ended() {
        return status == IntegrationTeamStatus.ARCHIVED;
    }

    public boolean ownedBy(UUID userId) {
        return ownerId.equals(userId);
    }
}
