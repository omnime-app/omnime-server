package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

/**
 * 모임 연동에서 나온 제안의 모임 쪽 사실(2026-10-05 연동 모임 서버 설계 3-②). 개인 제안에는 {@link #none()}이다.
 *
 * <p>모임 제안은 <b>한 줄을 멤버 모두가 함께 본다</b> — 누가 처리하면 모두에게서 사라진다(10/05 정함 Q3). 제안의 {@code userId}는
 * 연동한 사람(모임장)이고, 처리한 멤버는 {@code resolvedBy}다(자동으로 만들었으면 비어 있다).
 *
 * <p>{@code providerKey}·{@code roomId}·{@code roomName}은 카드의 "Slack · general"과 모임 일정의 출처다. 연동이 해제돼 잡이 지워져도 남은 제안이
 * 출처를 잃지 않게 만들 때 사본을 적는다. 보낸 사람 이름은 서버에 없다(묶음의 본뜬 별칭뿐이다).
 *
 * @param teamId 모임. 비어 있으면 개인 제안이다
 * @param roomId 제공자 안의 방 id — 모임 일정의 출처와 같은 방 재공지 판정이 이 값으로 맞댄다(이름은 바뀐다)
 */
public record ProposalTeam(UUID teamId, String providerKey, String roomId, String roomName, UUID resolvedBy) {

    private static final ProposalTeam NONE = new ProposalTeam(null, null, null, null, null);

    public static ProposalTeam none() {
        return NONE;
    }

    public static ProposalTeam of(UUID teamId, String providerKey, String roomId, String roomName) {
        return new ProposalTeam(teamId, providerKey, roomId, roomName, null);
    }

    public boolean present() {
        return teamId != null;
    }

    public ProposalTeam resolvedBy(UUID userId) {
        return new ProposalTeam(teamId, providerKey, roomId, roomName, userId);
    }
}
