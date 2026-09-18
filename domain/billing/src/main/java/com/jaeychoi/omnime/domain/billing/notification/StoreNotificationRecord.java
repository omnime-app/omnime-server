package com.jaeychoi.omnime.domain.billing.notification;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;

/**
 * 받은 알림의 기록. 같은 알림을 두 번 처리하지 않게 하고, 관리 콘솔이 "이 사람의 구독에 무슨 일이 있었나"를
 * 보여 주는 이력이 된다.
 *
 * @param userId 누구의 것인지 알아냈으면. 아직 앱이 거래를 보내기 전이라 모를 수 있다
 * @param outcome 처리 결과({@link HandleStoreNotification.Outcome})
 */
public record StoreNotificationRecord(
        String notificationId,
        String type,
        String subtype,
        StoreEnvironment environment,
        String originalTransactionId,
        UUID userId,
        String outcome,
        Instant signedAt,
        Instant receivedAt) {}
