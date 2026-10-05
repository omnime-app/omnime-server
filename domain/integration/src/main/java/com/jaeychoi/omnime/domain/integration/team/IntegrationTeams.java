package com.jaeychoi.omnime.domain.integration.team;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 연동 쪽이 모임에 묻는 창구. 연동은 모임에 붙지만 이 모듈은 모임 모듈을 볼 수 없어 {@code app:api}가 모임 저장소로 채운다.
 *
 * <p>모임장이 아니거나 보이지 않는 모임이거나 끝난 모임이면 구현이 모임 쪽 예외를 그대로 던진다(404 {@code TEAM_NOT_FOUND} · 403
 * {@code TEAM_OWNER_ONLY} · 410 {@code TEAM_ENDED}) — 이 모듈은 그 타입을 모르고 알 필요도 없다. 같은 사실을 연동 쪽 예외로 한 벌
 * 더 만들면 응답 코드가 두 곳에서 갈린다.
 */
public interface IntegrationTeams {

    /**
     * <b>사용자 → 모임</b> 차례로 잠그고, 이 사람이 진행 중인 모임의 모임장인지 잠근 뒤에 다시 확인한 다음 같은 트랜잭션에서
     * {@code work}를 한다. 연동을 붙이는 자리가 쓴다 — 한도 세기와 넣기 사이에 다른 붙이기가 끼어들지 못하고, 모임장 넘기기·종료가
     * 같은 모임 잠금을 잡으므로 넘기기 직전에 붙은 줄도 해제된다. 제공자 호출은 이 안에서 하지 않는다.
     */
    <T> T asActiveOwner(UUID userId, UUID teamId, Supplier<T> work);

    /** 잠그지 않고, 이 사람이 진행 중인 모임의 모임장인지 본다. 인가를 시작할 때 제공자 화면에 들어가기 전에 멈추게 한다. */
    IntegrationTeam requireActiveOwner(UUID userId, UUID teamId);

    /** 잠그지 않고, 이 사람에게 보이는 모임의 모임장인지 본다(삭제 대기 포함). 방·반영 방식·해제가 쓴다. */
    IntegrationTeam requireOwner(UUID userId, UUID teamId);

    /** 잠그지 않고, 이 사람에게 보이는 모임인지 본다. 멤버도 연동을 볼 수 있다. */
    IntegrationTeam requireMember(UUID userId, UUID teamId);

    /** 이 사람이 모임장인 진행 중·삭제 대기 모임, 들어온 차례. 설정 › 연동이 이 모임들만 보여 준다. */
    List<IntegrationTeam> ownedBy(UUID userId);
}
