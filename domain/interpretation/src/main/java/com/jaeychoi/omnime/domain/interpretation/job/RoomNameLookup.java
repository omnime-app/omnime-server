package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.Optional;
import java.util.UUID;

/**
 * 연동이 고른 방의 이름. 모임 제안에 출처 사본(카드의 "Slack · general")으로 남긴다 — 연동이 해제돼도 제안이 출처를 잃지 않게. 방은
 * {@code domain:integration}의 것이라 {@code app:api}가 채운다.
 */
@FunctionalInterface
public interface RoomNameLookup {

    RoomNameLookup NONE = (connectionId, externalRoomId) -> Optional.empty();

    Optional<String> nameOf(UUID connectionId, String externalRoomId);
}
