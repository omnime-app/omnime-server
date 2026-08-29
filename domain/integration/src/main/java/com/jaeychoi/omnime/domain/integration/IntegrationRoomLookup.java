package com.jaeychoi.omnime.domain.integration;

import java.util.List;

/**
 * 연동한 계정이 참여 중인 대화방 목록을 제공자에게 묻는 포트.
 *
 * <p>우리는 방 목록을 소유하지 않는다. 사용자가 방에 들어가고 나가는 것은 제공자 쪽에서 일어나므로,
 * 목록은 언제나 제공자에게 다시 묻는다. 우리가 저장하는 것은 그중 무엇을 골랐는지뿐이다.
 */
public interface IntegrationRoomLookup {

    List<IntegrationRoom> lookup(String providerKey, String accessToken);
}
