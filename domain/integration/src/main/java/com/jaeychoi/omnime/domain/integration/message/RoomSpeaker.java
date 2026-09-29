package com.jaeychoi.omnime.domain.integration.message;

/**
 * 방 단위로 한 번 받은 메시지의 <b>제공자와 말한 사람</b>. 이것이 있는 메시지가 방 묶음에 들어간다.
 *
 * <p>웹훅으로 받는 제공자(Slack·Webex·Discord)는 같은 방의 메시지를 한 번 받아 고른 사람 모두에게 나눠 준다. 그런 메시지는
 * 관문을 통과해도 곧바로 사람마다 나뉘지 않고 방의 묶음 통에 모였다가, 방이 조용해지면 한 번에 읽힌다 — 여러 사람이 주고받은
 * 말의 결론은 한 번에 읽어야 보인다. 묶음 통의 열쇠가 (제공자, 방)이라 제공자를 함께 든다.
 *
 * <p>{@code externalAuthorId}는 제공자 안의 사용자 id다. 묶음 안에서 같은 사람인지 가리는 데만 쓰이고, 가명(A, B, C …)으로
 * 바뀐 뒤에는 남지 않는다. 제공자가 적어 보내지 않았으면 비어 있다 — 그런 말은 모두 한 사람으로 읽힌다.
 */
public record RoomSpeaker(String providerKey, String externalAuthorId) {}
