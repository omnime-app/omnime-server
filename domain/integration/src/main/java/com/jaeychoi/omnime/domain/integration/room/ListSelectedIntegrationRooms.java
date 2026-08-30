package com.jaeychoi.omnime.domain.integration.room;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionNotFoundException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;

import lombok.RequiredArgsConstructor;

/**
 * 사용자가 고른 방만 우리 저장소에서 읽는다.
 *
 * <p>{@link ListIntegrationRooms}와 나뉜 이유는 값이 아니라 비용이다. 고른 방을 보여주는 화면은 우리
 * 테이블만 읽으면 되는데, 전체 목록과 한 엔드포인트를 쓰면 화면을 열 때마다 외부 API를 부르게 된다.
 * 제공자가 느리거나 흔들리면 "내가 고른 방"조차 뜨지 않는다.
 */
@RequiredArgsConstructor
public class ListSelectedIntegrationRooms {

    private final IntegrationConnectionRepository connections;
    private final IntegrationRoomRepository rooms;

    public List<IntegrationRoomSelection> list(UUID userId, UUID connectionId) {
        IntegrationConnection connection = connections
                .findByIdAndUserId(connectionId, userId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId));

        return rooms.findAllByConnectionId(connection.id()).stream()
                .map(room -> new IntegrationRoomSelection(room.externalId(), room.name(), true))
                .toList();
    }
}
