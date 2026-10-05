package com.jaeychoi.omnime.domain.integration.room;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionNotFoundException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;

import lombok.RequiredArgsConstructor;

/**
 * 사용자가 고른 방만 우리 저장소에서 읽는다.
 *
 * <p>{@link ListIntegrationRooms}와 나뉜 이유는 값이 아니라 비용이다. 고른 방을 보여주는 화면은 우리
 * 테이블만 읽으면 되는데, 전체 목록과 한 엔드포인트를 쓰면 화면을 열 때마다 외부 API를 부르게 된다.
 * 제공자가 느리거나 흔들리면 "내가 고른 방"조차 뜨지 않는다.
 *
 * <p>모임 멤버 누구나 본다 — 이 모임이 무엇을 읽고 있는지 모임이 알아야 한다(10/05 정함 Q2).
 */
@RequiredArgsConstructor
public class ListSelectedIntegrationRooms {

    private final IntegrationConnectionRepository connections;
    private final IntegrationRoomRepository rooms;
    private final IntegrationTeams teams;

    public List<IntegrationRoomSelection> list(UUID userId, UUID teamId, UUID connectionId) {
        teams.requireMember(userId, teamId);
        IntegrationConnection connection = connections
                .findLiveByIdAndTeamId(connectionId, teamId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId));

        return rooms.findAllByConnectionId(connection.id()).stream()
                .map(room -> new IntegrationRoomSelection(room.externalId(), room.name(), true))
                .toList();
    }
}
