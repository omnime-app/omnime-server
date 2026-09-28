package com.jaeychoi.omnime.domain.integration.room;

import java.util.List;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionGateway;

/**
 * 연동 하나가 볼 수 있는 대화방 목록을 제공자에게 묻는 포트.
 *
 * <p>우리는 방 목록을 소유하지 않는다. 사용자가 방에 들어가고 나가는 것은 제공자 쪽에서 일어나므로,
 * 목록은 언제나 제공자에게 다시 묻는다. 우리가 저장하는 것은 그중 무엇을 골랐는지뿐이다.
 *
 * <p>제공자 키와 토큰이 아니라 {@link IntegrationConnection}을 통째로 받는다. 인가가 계정이 아니라
 * <b>그 계정이 고른 공간</b>에 걸리는 제공자가 있고(Discord의 길드), 그때 목록은 그 공간의 것이어야
 * 한다. 무엇이 붙어 있는지는 연동 행의 {@code externalAccountId}에만 있으므로 그 값이 닿지 않으면
 * 어댑터는 사용자가 속한 공간 전부를 펼치게 되고, 목록에는 이름과 다른 서버의 방이 섞여 들어온다.
 * 필요한 값만 골라 넘기지 않는 이유는 {@link MessageSubscriptionGateway}와 같다 — 제공자마다 무엇을
 * 봐야 하는지가 달라서, 골라 넘기면 어댑터가 하나 늘 때마다 포트 시그니처가 함께 자란다.
 */
public interface IntegrationRoomLookup {

    List<IntegrationRoom> lookup(IntegrationConnection connection);
}
