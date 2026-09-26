package com.jaeychoi.omnime.domain.integration.poll;

/**
 * 제공자가 호출 한도에 걸렸다고 답했다(밴드 1001 앱 한도·1002 사용자 한도·1003 연속 호출). 곧바로 다시
 * 부르면 같은 답이 오고 한도만 더 깎인다 — 그 방의 다음 차례를 뒤로 민다.
 */
public class RoomPostsThrottledException extends RoomPostsUnavailableException {

    public RoomPostsThrottledException(String message) {
        super(message);
    }
}
