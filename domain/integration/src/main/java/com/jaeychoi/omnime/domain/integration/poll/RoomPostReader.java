package com.jaeychoi.omnime.domain.integration.poll;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;

/**
 * 새 글을 알려 주는 푸시가 없는 제공자(네이버 밴드)의 방에서 글을 읽는다. 제공자마다 하나이고
 * {@link #providerKey}로 고른다 — 이 어댑터가 있는 제공자가 곧 주기적으로 읽는 제공자다.
 *
 * <p>목록은 <b>마지막으로 고친 순</b>이어야 한다. 고친 옛 글이 맨 위로 올라와야 {@link PollDueRooms}가
 * 첫 쪽만 보고도 바뀐 것을 찾고, 바뀌지 않은 글이 이어지는 곳에서 멈출 수 있다.
 */
public interface RoomPostReader {

    /** {@code integration_providers.provider_key}와 같은 값. */
    String providerKey();

    /**
     * @param cursor 처음 쪽이면 {@code null}, 아니면 앞 쪽의 {@link PolledPostPage#nextCursor()}
     * @throws IntegrationAccessTokenRejectedException 토큰이 거절됐다 — 다시 연결해야 한다
     * @throws RoomPostsThrottledException 제공자가 호출 한도를 말했다 — 물러서야 한다
     * @throws RoomPostsUnavailableException 그 밖에 이번에는 읽지 못했다
     */
    PolledPostPage read(IntegrationConnection connection, String externalRoomId, String cursor);
}
