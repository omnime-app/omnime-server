package com.jaeychoi.omnime.domain.billing.notification;

import java.util.List;
import java.util.UUID;

public interface StoreNotificationLog {

    /** 처음 받은 알림이면 남기고 참. 이미 받은 알림이면 아무것도 쓰지 않고 거짓이다. */
    boolean recordIfNew(StoreNotificationRecord record);

    /** 처리한 뒤 누구의 것이었고 어떻게 됐는지를 채운다. */
    void complete(String notificationId, UUID userId, String outcome);

    /** 한 사람의 알림, 최근 것부터. */
    List<StoreNotificationRecord> findByUserId(UUID userId, int limit);
}
