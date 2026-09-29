package com.jaeychoi.omnime.domain.integration.message.membership;

import java.util.UUID;

/**
 * "이 연동이 지금 이 방의 구성원인가"를 기억하는 열쇠.
 *
 * <p>구성원을 제공자 쪽 계정이 아니라 <b>우리 연동</b>으로 가리킨다. 제공자마다 사람을 가리키는 값이
 * 다르고(Webex person id, Slack {@code team:user}), Discord 연동은 사람이 아니라 길드를 가리켜 연동
 * 행만으로는 사람 id를 알 수 없다. 연동 하나는 제공자 쪽 사람 하나를 대신하므로 이 열쇠로 충분하다.
 */
public record RoomMemberKey(String providerKey, String externalRoomId, UUID connectionId) {}
