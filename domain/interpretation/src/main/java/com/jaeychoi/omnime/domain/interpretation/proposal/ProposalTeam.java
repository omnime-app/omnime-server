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
 * <p><b>요청한 사람만 보는 모임 제안</b>({@code asked})도 있다 — AI 대화에서 {@code @}으로 모임을 골라 말한 것이다. 받아들이면 그 모임
 * 일정이 되는 것은 같지만, 대화에서 나온 카드라 <b>말한 사람에게만</b> 보이고 다른 멤버의 "AI가 찾은 일정"에 오르지 않는다. 출처
 * 사본은 없다.
 *
 * @param teamId 모임. 비어 있으면 개인 제안이다
 * @param roomId 제공자 안의 방 id — 모임 일정의 출처와 같은 방 재공지 판정이 이 값으로 맞댄다(이름은 바뀐다)
 * @param asked AI 대화에서 모임을 골라 요청했다 — 요청한 사람({@code userId})만 본다
 * @param settings AI 대화에서 고른 모임이면 말에서 읽은 모임 설정(함께할 멤버·신청·참여자 편집·유형). 모임 연동 제안과 이 칸이 생기기 전의
 *     제안에는 비어 있다 — 그때 카드는 예전처럼 확인 시트를 연다
 */
public record ProposalTeam(
        UUID teamId,
        String providerKey,
        String roomId,
        String roomName,
        UUID resolvedBy,
        boolean asked,
        AskedTeamSettings settings) {

    private static final ProposalTeam NONE = new ProposalTeam(null, null, null, null, null, false, null);

    /** 모임 연동에서 나온, 멤버 모두가 함께 보는 제안. */
    public ProposalTeam(UUID teamId, String providerKey, String roomId, String roomName, UUID resolvedBy) {
        this(teamId, providerKey, roomId, roomName, resolvedBy, false, null);
    }

    public ProposalTeam(
            UUID teamId, String providerKey, String roomId, String roomName, UUID resolvedBy, boolean asked) {
        this(teamId, providerKey, roomId, roomName, resolvedBy, asked, null);
    }

    public static ProposalTeam none() {
        return NONE;
    }

    public static ProposalTeam of(UUID teamId, String providerKey, String roomId, String roomName) {
        return new ProposalTeam(teamId, providerKey, roomId, roomName, null);
    }

    /** AI 대화에서 이 모임을 골라 요청한 제안. 요청한 사람만 본다. */
    public static ProposalTeam asked(UUID teamId) {
        return asked(teamId, null);
    }

    /** 말에서 읽은 모임 설정과 함께. */
    public static ProposalTeam asked(UUID teamId, AskedTeamSettings settings) {
        return new ProposalTeam(teamId, null, null, null, null, true, settings);
    }

    public boolean present() {
        return teamId != null;
    }

    /** 멤버 모두가 함께 보는 모임 제안이다(모임 연동). */
    public boolean shared() {
        return present() && !asked;
    }

    public ProposalTeam resolvedBy(UUID userId) {
        return new ProposalTeam(teamId, providerKey, roomId, roomName, userId, asked, settings);
    }
}
