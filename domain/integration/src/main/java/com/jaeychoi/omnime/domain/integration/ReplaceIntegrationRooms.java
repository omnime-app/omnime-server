package com.jaeychoi.omnime.domain.integration;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;

/**
 * 사용자가 고른 방을 저장한다. 받은 목록으로 통째로 갈아 끼운다.
 *
 * <p>추가·삭제를 따로 받지 않는 이유는 클라이언트가 순서를 틀렸을 때 서버 상태가 사용자가 본 화면과
 * 어긋나기 때문이다. 빈 목록은 "아무것도 고르지 않았다"는 뜻이고 그대로 반영된다.
 *
 * <p>이름은 요청이 아니라 제공자에게서 가져온다. 클라이언트가 보낸 이름을 믿으면 아무 문자열이나
 * 저장되고, 애초에 그 방이 이 계정의 방인지도 확인할 수 없다.
 */
@RequiredArgsConstructor
public class ReplaceIntegrationRooms {

    private final ListIntegrationRooms rooms;
    private final IntegrationRoomRepository repository;

    /**
     * 제공자가 주지 않은 방 id는 무시한다. 사용자가 나간 방이거나 이 계정의 방이 아니고, 이름을 알 수
     * 없어 저장할 수도 없다. 무엇이 실제로 저장됐는지는 반환값이 말해 준다.
     */
    public List<IntegrationRoomSelection> replace(UUID userId, UUID connectionId, Collection<String> externalRoomIds) {
        List<IntegrationRoomSelection> available = rooms.list(userId, connectionId);
        Set<String> requested = Set.copyOf(externalRoomIds);

        List<IntegrationRoom> selected = available.stream()
                .filter(room -> requested.contains(room.externalId()))
                .map(room -> new IntegrationRoom(room.externalId(), room.name()))
                .toList();
        repository.replaceAll(connectionId, selected);

        Set<String> stored = selected.stream().map(IntegrationRoom::externalId).collect(Collectors.toSet());
        return available.stream()
                .map(room -> new IntegrationRoomSelection(
                        room.externalId(), room.name(), stored.contains(room.externalId())))
                .toList();
    }
}
