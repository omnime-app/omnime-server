package com.jaeychoi.omnime.domain.integration.message.membership;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;

/**
 * 연동한 사람이 <b>지금</b> 그 방의 구성원인지 제공자에게 묻는다. 제공자마다 하나씩 있고
 * {@link #providerKey}로 고른다.
 *
 * <p>방을 고른 기록만으로는 부족하다. 방은 고를 때 그 사람의 토큰으로 본 목록에서 골랐지만, 그 뒤에 방을
 * 나갔거나 내보내졌어도 고른 기록은 남는다. 같은 방의 메시지를 한 번 받아 나눠 주면서부터는 그 사람의
 * 웹훅이 오지 않아도 다른 사람 몫으로 받은 메시지가 그에게 간다 — 나간 방의 대화를 건네면 안 된다.
 *
 * <p>호출자는 갱신을 마친 연결을 넘긴다.
 */
public interface RoomMembershipGateway {

    /** {@code integration_providers.provider_key}와 같은 값. */
    String providerKey();

    /**
     * @return 제공자가 구성원이라고 답했으면 참, 아니라고 답했으면 거짓
     * @throws RoomMembershipUnavailableException 제공자가 어느 쪽으로도 답하지 못했다
     */
    boolean isMember(IntegrationConnection connection, String externalRoomId);
}
