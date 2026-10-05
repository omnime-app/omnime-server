package com.jaeychoi.omnime.app.api.config;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.domain.interpretation.job.RoomNameLookup;

import lombok.RequiredArgsConstructor;

/** 모임 제안에 남길 방 이름을 연동이 고른 방에서 읽는다. 제공자에게 다시 묻지 않는다. */
@RequiredArgsConstructor
final class IntegrationRoomNames implements RoomNameLookup {

    private final IntegrationRoomRepository rooms;

    @Override
    public Optional<String> nameOf(UUID connectionId, String externalRoomId) {
        return rooms.findAllByConnectionId(connectionId).stream()
                .filter(room -> room.externalId().equals(externalRoomId))
                .findFirst()
                .map(IntegrationRoom::name);
    }
}
