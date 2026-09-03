package com.jaeychoi.omnime.domain.notification;

import java.time.Instant;
import java.util.UUID;

/**
 * 이미 보낸 알림을 두 번 보내지 않게 하는 자리.
 *
 * <p><b>잠금이 아니라 여기가 본체다.</b> 잠금은 헛일을 줄이지만 빠져나가는 길이 여럿이다 — Redis
 * 장애 조치, 실행이 수명을 넘김, 배치 중간에 죽어 다시 돎, 발송 재시도. 전부 "이미 보낸 것을 또
 * 보낸다"로 끝난다. 표를 먼저 끊으면 서버가 몇 대든 발송은 한 번이다.
 */
public interface PushDeliveryLedger {

    /**
     * 이 알림을 보낼 권리를 끊는다. 처음이면 {@code true}, 이미 누가 가져갔으면 {@code false}다.
     *
     * <p>보기와 끊기가 나뉘면 그 사이에 다른 대가 같은 것을 가져간다. 한 걸음이어야 한다.
     */
    boolean claim(UUID userId, NotificationKey notificationKey, Instant now);

    /** 오래된 표를 버린다. 중복을 막아야 하는 창이 지나면 남겨 둘 이유가 없다. */
    void forgetSentBefore(Instant threshold);
}
