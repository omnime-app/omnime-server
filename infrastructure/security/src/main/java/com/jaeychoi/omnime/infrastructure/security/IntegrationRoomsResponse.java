package com.jaeychoi.omnime.infrastructure.security;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;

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
 * {@link #ofRootArray}로 같은 모양에 맞춘 뒤 아래 규칙을 그대로 태운다. 그 길드 안의 채널 목록은
 * {@link Channel}이 따로 읽는다 — 채널의 {@code type}은 정수인데 Webex 방의 {@code type}은
 * 문자열({@code group}/{@code direct})이라 한 타입으로 읽으면 Webex 응답이 깨진다.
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
     * 길드 안의 채널 하나. Discord {@code GET /guilds/&#123;guild.id&#125;/channels}가 최상위 배열로 준다.
     *
     * <p>메시지가 오가는 것만 남긴다. 문서의 채널 타입 표에서 {@code GUILD_TEXT}(0)와
     * {@code GUILD_ANNOUNCEMENT}(5)가 그것이다. 음성(2)·스테이지(13)·디렉터리(14)에는 우리가 읽을
     * 메시지가 없고, 카테고리(4)는 채널을 담는 서랍이지 채널이 아니다. 포럼(15)과 미디어(16)는 문서가
     * "can only contain threads"라고 못박고 이 엔드포인트는 "Does not include threads"이므로, 골라도
     * 메시지가 직접 오지 않는다. 고를 수 없는 것을 목록에 보여 주면 사용자는 고장으로 읽는다.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Channel(String id, String name, Integer type) {

        private static final Set<Integer> MESSAGE_CHANNEL_TYPES = Set.of(0, 5);

        boolean carriesMessages() {
            return id != null
                    && !id.isBlank()
                    && name != null
                    && !name.isBlank()
                    && type != null
                    && MESSAGE_CHANNEL_TYPES.contains(type);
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
