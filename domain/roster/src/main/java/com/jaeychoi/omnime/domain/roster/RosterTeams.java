package com.jaeychoi.omnime.domain.roster;

import java.util.UUID;

/**
 * 근무표 쪽이 모임에 묻는 창구. {@code domain:roster}는 모임 모듈을 모르므로 모임장 확인을 {@code app:api}가 모임 저장소로
 * 채운다. 모임장이 아니거나 보이지 않거나 끝난 모임이면 <b>모임 쪽 예외를 그대로 던진다</b> — 응답 코드가 모임 화면과 같아야 한다.
 */
public interface RosterTeams {

    /** 읽기 — 끝난 모임의 근무표도 모임장은 본다. */
    RosterTeam requireOwner(UUID userId, UUID teamId);

    /** 쓰기 — 진행 중인 모임의 모임장만. */
    RosterTeam requireActiveOwner(UUID userId, UUID teamId);
}
