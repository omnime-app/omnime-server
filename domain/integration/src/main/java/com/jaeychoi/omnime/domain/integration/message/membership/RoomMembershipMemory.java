package com.jaeychoi.omnime.domain.integration.message.membership;

import java.util.Optional;

/**
 * 구성원 확인의 답을 잠깐(10분) 기억한다. 같은 방에서 메시지가 이어 올 때마다 제공자를 다시 부르지 않기
 * 위해서다. "그렇다"도 "아니다"도 기억한다.
 *
 * <p>기억하는 것은 좌표와 참·거짓뿐이다. 본문도, 제공자 쪽 사람 id도 없다.
 *
 * <p>10분이 곧 방을 나간 사람에게 메시지가 더 갈 수 있는 최대 시간이다. 그보다 짧게 잡으면 제공자 호출이
 * 늘고, 길게 잡으면 그 창이 넓어진다.
 */
public interface RoomMembershipMemory {

    Optional<Boolean> recall(RoomMemberKey key);

    void remember(RoomMemberKey key, boolean member);
}
