package com.jaeychoi.omnime.infrastructure.security;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.jaeychoi.omnime.domain.integration.IntegrationRoom;

/**
 * 제공자의 대화방 목록 응답. 제공자 DTO는 이 모듈 밖으로 나가지 않는다.
 *
 * <p>Webex는 {@code items[].id} / {@code items[].title}을, Slack {@code users.conversations}는
 * {@code channels[].id} / {@code channels[].name}을 준다. 둘 다 받아 두면 제공자를 늘릴 때 설정에
 * {@code rooms-url} 한 줄을 더하는 것으로 끝난다.
 *
 * <p>Discord {@code /users/@me/guilds}는 감싸는 객체 없이 최상위가 배열이다. 그 응답은
 * {@link #ofRootArray}로 같은 모양에 맞춘 뒤 아래 규칙을 그대로 태운다.
 *
 * <p>{@code ok}는 실패를 HTTP 200에 싣는 제공자(Slack)를 위한 것이다. 주지 않는 제공자는 상태 코드가
 * 실패를 말하므로 없음을 실패로 읽지 않는다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record IntegrationRoomsResponse(Boolean ok, String error, List<Room> items, List<Room> channels) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Room(String id, String title, String name) {

        boolean isUsable() {
            return id != null && !id.isBlank() && displayName() != null;
        }

        String displayName() {
            if (title != null && !title.isBlank()) {
                return title;
            }
            return name != null && !name.isBlank() ? name : null;
        }
    }

    /**
     * 최상위가 배열인 응답을 감싼다. 실패는 상태 코드로만 오므로 {@code ok}는 비운다 — 여기서
     * {@code false}를 넣으면 정상 응답이 실패로 읽힌다.
     */
    static IntegrationRoomsResponse ofRootArray(Room[] rooms) {
        List<Room> present = rooms == null
                ? List.of()
                : Arrays.stream(rooms).filter(Objects::nonNull).toList();
        return new IntegrationRoomsResponse(null, null, present, null);
    }

    boolean isFailure() {
        return Boolean.FALSE.equals(ok);
    }

    /**
     * 이름이 없는 방은 버린다. 사용자가 무엇을 고르는지 화면에서 알 수 없는 항목을 보여줄 이유가 없다.
     */
    List<IntegrationRoom> toRooms() {
        List<Room> rooms = items != null ? items : channels;
        if (rooms == null) {
            return List.of();
        }
        return rooms.stream()
                .filter(Room::isUsable)
                .map(room -> new IntegrationRoom(room.id(), room.displayName()))
                .toList();
    }
}
