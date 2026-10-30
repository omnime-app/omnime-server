package com.jaeychoi.omnime.domain.roster;

import java.util.Optional;
import java.util.UUID;

/**
 * 근무표 쪽이 모임에 묻는 창구. {@code domain:roster}는 모임 모듈을 모르므로 모임장 확인을 {@code app:api}가 모임 저장소로
 * 채운다. 모임장이 아니거나 보이지 않거나 끝난 모임이면 <b>모임 쪽 예외를 그대로 던진다</b> — 응답 코드가 모임 화면과 같아야 한다.
 */
public interface RosterTeams {

    /** 읽기 — 끝난 모임의 근무표도 모임장은 본다. */
    RosterTeam requireOwner(UUID userId, UUID teamId);

    /** 보기 — 이 모임이 보이는 멤버(모임장 포함). 근무표마다 누가 보는지는 근무표 쪽이 한 번 더 가른다. */
    RosterTeam requireMember(UUID userId, UUID teamId);

    /** 쓰기 — 진행 중인 모임의 모임장만. */
    RosterTeam requireActiveOwner(UUID userId, UUID teamId);

    /**
     * 멤버의 쓰기(신청·근무 바꾸기·물어보기 답) — 진행 중인 모임의 멤버(모임장 포함)만. 보이지 않으면 {@link #requireMember}와 같은 404, 끝난 모임이면
     * 모임장 쓰기와 같은 410 {@code TEAM_ENDED}다 — 끝난 모임은 보기만 한다.
     */
    RosterTeam requireActiveMember(UUID userId, UUID teamId);

    /** 진행 중인 모임인가 — 보는 사람이 없는 정기 작업이 쓴다. 모임이 없으면 거짓이다. */
    boolean active(UUID teamId);

    /** 지금 모임장 — 보는 사람이 없는 정기 작업이 쓴다(모임장은 넘겨질 수 있어 근무표를 만든 사람과 다를 수 있다). 모임이 없으면 비어 있다. */
    Optional<UUID> ownerOf(UUID teamId);
}
