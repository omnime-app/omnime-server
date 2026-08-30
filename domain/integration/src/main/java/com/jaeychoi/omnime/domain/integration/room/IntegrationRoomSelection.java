package com.jaeychoi.omnime.domain.integration.room;

/**
 * 방 하나와 그것을 사용자가 골랐는지.
 *
 * <p>목록과 선택 상태를 한 응답에 함께 싣는다. 나눠 두면 클라이언트가 두 번 조회해야 하고, 그 사이에
 * 선택이 바뀌면 두 응답이 서로 어긋난 화면을 만든다.
 */
public record IntegrationRoomSelection(String externalId, String name, boolean selected) {}
