package com.jaeychoi.omnime.domain.integration.message;

/**
 * 제공자 안에서 메시지 하나를 가리키는 열쇠 — 어느 제공자의, 어느 방의, 어느 메시지인가.
 *
 * <p><b>연동이 들어 있지 않다.</b> 같은 방을 여러 사람이 골랐어도 메시지는 하나이고, 이 열쇠는 그 하나를
 * 가리킨다. Webex는 구독한 사람마다 웹훅을 따로 보내 같은 메시지가 사람 수만큼 도착하는데, 연동을 열쇠에
 * 넣으면 그것들이 전부 다른 메시지로 보인다.
 *
 * <p>방 id를 함께 넣는 이유는 메시지 id가 방 안에서만 유일한 제공자가 있어서다 — Slack의 {@code ts}는
 * 채널 안에서만 유일하다.
 */
public record RoomMessageKey(String providerKey, String externalRoomId, String externalMessageId) {

    public static RoomMessageKey of(String providerKey, InboundMessageRef ref) {
        return new RoomMessageKey(providerKey, ref.externalRoomId(), ref.externalMessageId());
    }
}
