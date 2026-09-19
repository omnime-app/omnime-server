package com.jaeychoi.omnime.domain.billing.notification;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 받은 알림 기록의 인메모리 대역. */
public class InMemoryStoreNotificationLog implements StoreNotificationLog {

    private final Map<String, StoreNotificationRecord> byId = new LinkedHashMap<>();

    @Override
    public boolean recordIfNew(StoreNotificationRecord record) {
        return byId.putIfAbsent(record.notificationId(), record) == null;
    }

    @Override
    public void complete(String notificationId, UUID userId, String outcome) {
        StoreNotificationRecord current = byId.get(notificationId);
        byId.put(
                notificationId,
                new StoreNotificationRecord(
                        current.notificationId(),
                        current.type(),
                        current.subtype(),
                        current.environment(),
                        current.originalTransactionId(),
                        userId,
                        outcome,
                        current.signedAt(),
                        current.receivedAt()));
    }

    @Override
    public List<StoreNotificationRecord> findByUserId(UUID userId, int limit) {
        return byId.values().stream()
                .filter(record -> userId.equals(record.userId()))
                .sorted(Comparator.comparing(StoreNotificationRecord::receivedAt)
                        .reversed())
                .limit(limit)
                .toList();
    }

    public StoreNotificationRecord get(String notificationId) {
        return byId.get(notificationId);
    }

    public int count() {
        return byId.size();
    }
}
