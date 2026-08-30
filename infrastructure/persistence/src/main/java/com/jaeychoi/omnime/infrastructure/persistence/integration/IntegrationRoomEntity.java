package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 사용자가 고른 대화방. 연동 행에 딸려 있고 {@code provider_key}를 두지 않는다 — 연동 행이 이미 갖고
 * 있어 조인 한 번이면 되고, 두면 같은 사실의 출처가 둘이 되어 어긋날 수 있다.
 */
@Entity
@Table(name = "integration_rooms")
class IntegrationRoomEntity {

    @Id
    private UUID id;

    @Column(name = "connection_id", nullable = false)
    private UUID connectionId;

    @Column(name = "external_room_id", nullable = false)
    private String externalRoomId;

    @Column(nullable = false)
    private String name;

    protected IntegrationRoomEntity() {}

    private IntegrationRoomEntity(UUID connectionId, IntegrationRoom room) {
        this.id = UuidV7.generate();
        this.connectionId = connectionId;
        this.externalRoomId = room.externalId();
        this.name = room.name();
    }

    static IntegrationRoomEntity from(UUID connectionId, IntegrationRoom room) {
        return new IntegrationRoomEntity(connectionId, room);
    }

    IntegrationRoom toDomain() {
        return new IntegrationRoom(externalRoomId, name);
    }
}
