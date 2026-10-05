package com.jaeychoi.omnime.domain.integration.connection;

import java.util.List;

import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;

/** 모임에 붙은 연동 하나와 그 연동이 고른 방. */
public record TeamIntegration(IntegrationConnection connection, List<IntegrationRoom> rooms) {

    public TeamIntegration {
        rooms = List.copyOf(rooms);
    }
}
