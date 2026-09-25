package com.jaeychoi.omnime.infrastructure.integration;

import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;

/**
 * 제공자의 대화방 목록 응답. 제공자 DTO는 이 모듈 밖으로 나가지 않는다.
 *
 * <p>Webex는 {@code items[].id} / {@code items[].title}을, Slack {@code users.conversations}는
 * {@code channels[].id} / {@code channels[].name}을 준다. 둘 다 받아 두면 제공자를 늘릴 때 설정에
 * {@code rooms-url} 한 줄을 더하는 것으로 끝난다.
 *
 * <p>Discord의 방은 길드 안의 채널이고 {@link Channel}이 따로 읽는다 — 최상위가 배열이라 이 타입으로
 * 감싸이지 않고, 채널의 {@code type}은 정수인데 Webex 방의 {@code type}은 문자열({@code group}/
 * {@code direct})이라 한 타입으로 읽으면 Webex 응답이 깨진다.
 *
 * <p>{@code ok}는 실패를 HTTP 200에 싣는 제공자(Slack)를 위한 것이다. 주지 않는 제공자는 상태 코드가
 * 실패를 말하므로 없음을 실패로 읽지 않는다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record IntegrationRoomsResponse(
        Boolean ok,
        String error,
        List<Room> items,
        List<Room> channels,
        @JsonProperty("result_code") Integer resultCode,
        @JsonProperty("result_data") BandList resultData) {

    /** 밴드가 토큰을 거절했다는 코드(문서: "Authentication failure; no access token exists or it has expired"). */
    private static final int BAND_UNAUTHORIZED = 10401;

    /** 밴드 {@code GET /v2.1/bands}의 {@code result_data}. 방은 사용자가 가입한 밴드다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record BandList(List<Band> bands) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Band(@JsonProperty("band_key") String bandKey, String name) {
        boolean isUsable() {
            return bandKey != null && !bandKey.isBlank() && name != null && !name.isBlank();
        }
    }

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

    /** Slack은 {@code ok=false}, 밴드는 {@code result_code}가 1이 아닐 때 실패다. HTTP는 둘 다 200일 수 있다. */
    boolean isFailure() {
        return Boolean.FALSE.equals(ok) || (resultCode != null && resultCode != 1);
    }

    boolean rejectsToken() {
        return resultCode != null && resultCode == BAND_UNAUTHORIZED;
    }

    /** 실패 이유. Slack은 {@code error}, 밴드는 {@code result_code}로 말한다. */
    @Override
    public String error() {
        if (error != null && !error.isBlank()) {
            return error;
        }
        return resultCode != null && resultCode != 1 ? "result_code " + resultCode : null;
    }

    /**
     * 이름이 없는 방은 버린다. 사용자가 무엇을 고르는지 화면에서 알 수 없는 항목을 보여줄 이유가 없다.
     */
    List<IntegrationRoom> toRooms() {
        if (resultData != null && resultData.bands() != null) {
            return resultData.bands().stream()
                    .filter(Band::isUsable)
                    .map(band -> new IntegrationRoom(band.bandKey(), band.name()))
                    .toList();
        }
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
