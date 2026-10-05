package com.jaeychoi.omnime.domain.integration.connection;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IntegrationConnectionRepository {

    /**
     * 이 사람이 연동한 줄 전부(해제를 기다리는 줄 포함), 연결한 순서대로. 탈퇴 정리처럼 남김없이 훑어야 하는 자리만 쓴다.
     */
    List<IntegrationConnection> findAllByUserId(UUID userId);

    /**
     * 연동 수 한도가 세는 수 — 이 사람이 연동했고 해제를 기다리지 않는 줄. 연동은 모임장만 붙이고 모임장이 바뀌거나 모임이 끝나면
     * 해제 요청이 적히므로, 내가 모임장인 모임들(진행 중·삭제 대기)에 붙인 연동의 합계가 된다.
     */
    int countLiveByUserId(UUID userId);

    /** 이 모임에 붙은 연동 중 해제를 기다리지 않는 것, 연결한 순서대로. */
    List<IntegrationConnection> findLiveByTeamId(UUID teamId);

    /**
     * 모임까지 함께 확인한다. 다른 모임의 연동이거나 해제를 기다리는 줄이면 빈 값이다 — 경로의 모임과 연동의 모임이 다르면
     * 404다.
     */
    Optional<IntegrationConnection> findLiveByIdAndTeamId(UUID id, UUID teamId);

    /**
     * 사용자를 모르는 채 연결 하나를 찾는다. 로그인 토큰이 없는 경로 — 수신과 선별 워커, 해석의 반영 방식 판정 — 만 쓴다.
     * 사용자가 부르는 경로는 반드시 {@link #findLiveByIdAndTeamId}를 써서 남의 모임 연동에 닿지 못하게 한다.
     */
    Optional<IntegrationConnection> findById(UUID id);

    /**
     * 같은 계정을 이 모임에 다시 연동했는지 본다(해제를 기다리는 줄은 빼고). {@code providerKey}만으로 찾으면 Slack에서 두 번째
     * 워크스페이스가 첫 번째를 덮어쓴다 — 토큰이 워크스페이스마다 따로이므로 다른 계정은 다른 연동이다. 같은 계정을 다른 모임에
     * 붙이는 것은 연동 하나가 더 생기는 것이다(규칙 R3).
     */
    Optional<IntegrationConnection> findLiveByTeamIdAndProviderKeyAndExternalAccountId(
            UUID teamId, String providerKey, String externalAccountId);

    /**
     * 이 모임의 살아 있는 연동 모두에 해제 요청을 적고 그 id를 돌려준다. 모임 잠금 안에서 부른다 — 모임장 넘기기·종료·완전 삭제와
     * 연동 붙이기가 같은 잠금으로 줄을 서서, 넘기기 직전에 붙은 줄까지 해제된다.
     */
    List<UUID> requestDisconnectByTeamId(UUID teamId, IntegrationDisconnectReason reason, Instant at);

    /** 해제를 기다리는 줄을 요청이 이른 차례로 {@code limit}개까지. 해제 작업이 쓴다. */
    List<IntegrationConnection> findDisconnectRequested(int limit);

    /**
     * 들어온 메시지를 받을 사람을 찾는다 — 이 제공자의 이 방을 고른 연동 전부, 연결한 순서대로. 그
     * 요청에는 로그인 토큰이 없어 사용자를 먼저 알 수 없고, 이벤트가 말해 주는 것은 제공자 쪽 방뿐이다.
     *
     * <p><b>이벤트를 보낸 계정이 아니라 방에서 출발한다.</b> 같은 방을 다섯 명이 골랐으면 메시지는 한 번
     * 받아 다섯 명에게 나눠 준다. 계정에서 출발하면 Webex처럼 사람마다 따로 알려 오는 제공자에서 같은
     * 메시지를 사람 수만큼 받아 오고, Slack처럼 설치 하나만 알려 주는 제공자에서는 나머지 사람이 조용히
     * 빠진다.
     *
     * <p><b>받는 연동만 돌려준다</b> — 해제를 기다리지 않고, 붙은 모임이 진행 중({@code ACTIVE})인 연동. 모임이 삭제 대기면
     * 멈추고 되살리면 저절로 다시 받는다(상태를 두 곳에 두지 않는다). 종료된 모임의 연동은 해제되므로 여기 올 일이 없지만 조건이
     * 막아 준다.
     *
     * <p>연결 상태는 거르지 않는다. 재동의가 필요한지는 시각에 따라 달라지므로({@link
     * IntegrationConnection#statusAt}) 부르는 쪽이 지금 시각으로 가른다.
     */
    List<IntegrationConnection> findAllSelectingRoom(String providerKey, String externalRoomId);

    /**
     * 곧 갱신이 필요해지는 연동을 {@code limit}개까지, 만료가 이른 순서로 찾는다.
     * {@link TouchIntegrationConnections}가 미리 훑을 대상을 고르는 데만 쓴다.
     *
     * <p>규칙이 셋이고 구현마다 어긋나면 안 된다.
     *
     * <ul>
     *   <li>저장된 상태가 {@code CONNECTED}인 것만. 이미 재동의가 필요한 연동은 다시 두들겨도
     *       달라지는 것이 없고, 제공자에게 소용없는 요청만 남는다
     *   <li>{@code accessTokenExpiresAt}이 있고 {@code threshold} 이하인 것만. 만료가 없는 토큰은
     *       갱신할 이유가 없다
     *   <li>만료가 이른 것부터. 상한에 걸려 잘리는 쪽은 언제나 덜 급한 연동이어야 한다
     * </ul>
     *
     * <p>전량을 훑지 않는다. 이 질의는 주기적으로 돌고, 대상이 아닌 연동이 늘어난다고 해서 한 회차가
     * 무거워지면 안 된다.
     */
    List<IntegrationConnection> findConnectedExpiringBefore(Instant threshold, int limit);

    IntegrationConnection save(IntegrationConnection connection);

    /** 모임 확인은 호출자 책임이다. 존재를 이미 확인한 id만 넘긴다. */
    void deleteById(UUID id);
}
