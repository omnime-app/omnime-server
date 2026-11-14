package com.jaeychoi.omnime.domain.notification;

/**
 * {@link SendPushNotification} 한 번의 결과.
 *
 * <p>대부분의 트리거는 이 값을 보지 않는다 — 보내고 잊는다. 몇 명에게 닿았는지를 세어야 하는 발송(광고성 푸시)만
 * 읽는다.
 */
public enum PushSendOutcome {

    /** 제공자가 한 대 이상의 기기에서 받았다. */
    DELIVERED,

    /** 보내려 했지만 어느 기기도 받지 않았다 — 기기가 없거나, 제공자가 거절했거나, 연결이 실패했다. 다시 보낼 실패면 줄에 올라 있다. */
    UNDELIVERED,

    /** 표를 끊었고 커밋 뒤에 보낸다 — 트랜잭션 안에서 불렀다. 결과는 아직 모른다. */
    QUEUED,

    /** 보내지 않았다 — 탈퇴했거나, 이 갈래를 받지 않기로 했거나, 같은 알림이 이미 나갔다. */
    SKIPPED
}
