package com.jaeychoi.omnime.domain.integration.connection;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.authorization.IntegrationQuota;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomQuota;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeam;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;

import lombok.RequiredArgsConstructor;

/**
 * 모임에 붙은 연동을 읽는다. 자리가 둘이다.
 *
 * <ul>
 *   <li><b>설정 › 연동</b>({@link #overview}) — <b>내가 연동한 것</b>만, 내가 모임장인 모임(진행 중·삭제 대기)별로 묶는다. 연동이
 *       없는 모임도 칸이 온다. 멤버로만 있는 모임의 연동은 오지 않는다(10/05 사용자: "내가 모임장으로 있는 곳의 연동 정보만")
 *   <li><b>모임 화면</b>({@link #ofTeam}) — 멤버 누구나 이 모임이 무엇을 읽고 있는지 본다. 끝난 모임은 연동이 해제됐으므로 빈 목록이다
 * </ul>
 *
 * <p>상태는 저장된 값이 아니라 지금 시점으로 계산해 내려보낸다. 고른 방 이름은 우리 테이블에서만 읽는다 — 제공자를 부르지 않는다.
 */
@RequiredArgsConstructor
public class ListTeamIntegrations {

    private final IntegrationTeams teams;
    private final IntegrationConnectionRepository connections;
    private final IntegrationRoomRepository rooms;
    private final IntegrationQuota quota;
    private final IntegrationRoomQuota roomQuota;
    private final Clock clock;

    public IntegrationOverview overview(UUID userId) {
        Instant now = clock.instant();
        List<TeamIntegrations> owned = teams.ownedBy(userId).stream()
                .map(team -> new TeamIntegrations(team, connectionsOf(team, now)))
                .toList();
        return new IntegrationOverview(quota.used(userId), quota.limit(userId), roomQuota.limit(userId), owned);
    }

    /** 이 모임의 연동. 멤버가 아니면(또는 멤버에게 보이지 않는 삭제 대기 모임이면) 모임 쪽 404다. */
    public TeamIntegrations ofTeam(UUID userId, UUID teamId) {
        IntegrationTeam team = teams.requireMember(userId, teamId);
        return new TeamIntegrations(team, team.ended() ? List.of() : connectionsOf(team, clock.instant()));
    }

    /** 모임장이 연동 하나를 다시 읽는다(반영 방식을 바꾼 뒤·새로고침 뒤의 응답). */
    public TeamIntegration one(IntegrationConnection connection) {
        return new TeamIntegration(
                connection.withEffectiveStatusAt(clock.instant()), rooms.findAllByConnectionId(connection.id()));
    }

    private List<TeamIntegration> connectionsOf(IntegrationTeam team, Instant now) {
        return connections.findLiveByTeamId(team.id()).stream()
                .map(connection -> new TeamIntegration(
                        connection.withEffectiveStatusAt(now), rooms.findAllByConnectionId(connection.id())))
                .toList();
    }
}
