package com.jaeychoi.omnime.domain.notification;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 발송 기록의 인메모리 대역. 상태(보내는 중·보냄·실패)·시도 번호 울타리·맡음·만료를 {@code JdbcPushDeliveryLedger}와 같은 뜻으로 흉내
 * 낸다. 같은 순간에 여럿이 겨루는 일은 흉내 내지 않는다 — 그것은 Postgres에 건 시험이 본다.
 */
public class InMemoryPushDeliveryLedger implements PushDeliveryLedger {

    /** 한 줄. */
    public record Row(
            PendingPush push, String status, int attempts, Instant nextAttemptAt, Instant expiresAt, Instant sentAt) {}

    private final Map<String, Row> rows = new LinkedHashMap<>();
    private final boolean forgetsKeys;

    public InMemoryPushDeliveryLedger() {
        this(false);
    }

    private InMemoryPushDeliveryLedger(boolean forgetsKeys) {
        this.forgetsKeys = forgetsKeys;
    }

    /** 같은 열쇠를 막지 않는 대역 — 부를 때마다 새 표다. 중복 막기가 아니라 보내는 흐름만 보는 시험이 쓴다. */
    public static InMemoryPushDeliveryLedger forgettingKeys() {
        return new InMemoryPushDeliveryLedger(true);
    }

    private static String id(UUID userId, NotificationKey key) {
        return userId + "|" + key.value();
    }

    @Override
    public synchronized boolean claim(PendingPush push, Instant now, Instant leaseUntil, Instant expiresAt) {
        if (forgetsKeys) {
            rows.remove(id(push.userId(), push.key()));
        }
        return rows.putIfAbsent(
                        id(push.userId(), push.key()),
                        new Row(push, "CLAIMED", push.attempt(), leaseUntil, expiresAt, now))
                == null;
    }

    @Override
    public synchronized boolean takeFirst(UUID userId, NotificationKey key, Instant leaseUntil) {
        Row row = rows.get(id(userId, key));
        if (row == null || !row.status().equals("CLAIMED") || row.attempts() != 0) {
            return false;
        }
        put(new Row(row.push(), "CLAIMED", 1, leaseUntil, row.expiresAt(), row.sentAt()));
        return true;
    }

    @Override
    public synchronized void markSent(UUID userId, NotificationKey key, int attempt, Instant now) {
        finish(userId, key, attempt, "SENT");
    }

    @Override
    public synchronized void markFailed(UUID userId, NotificationKey key, int attempt, Instant now) {
        finish(userId, key, attempt, "FAILED");
    }

    private void finish(UUID userId, NotificationKey key, int attempt, String status) {
        Row row = rows.get(id(userId, key));
        if (row != null && row.status().equals("CLAIMED") && row.attempts() == attempt) {
            put(new Row(row.push(), status, attempt, null, row.expiresAt(), row.sentAt()));
        }
    }

    @Override
    public synchronized void retryAt(UUID userId, NotificationKey key, int attempt, Instant nextAttemptAt) {
        Row row = rows.get(id(userId, key));
        if (row != null && row.status().equals("CLAIMED") && row.attempts() == attempt) {
            put(new Row(row.push(), "CLAIMED", attempt, nextAttemptAt, row.expiresAt(), row.sentAt()));
        }
    }

    @Override
    public synchronized Optional<PendingPush> takeDue(Instant now, Instant leaseUntil, int maxAttempts) {
        Optional<Row> due = rows.values().stream()
                .filter(row -> row.status().equals("CLAIMED")
                        && !row.nextAttemptAt().isAfter(now)
                        && row.expiresAt().isAfter(now)
                        && row.attempts() < maxAttempts)
                .min(Comparator.comparing(Row::nextAttemptAt));
        return due.map(row -> {
            int next = row.attempts() + 1;
            put(new Row(row.push(), "CLAIMED", next, leaseUntil, row.expiresAt(), row.sentAt()));
            return row.push().withAttempt(next);
        });
    }

    @Override
    public synchronized int giveUpDue(Instant now, int maxAttempts) {
        int closed = 0;
        for (Row row : rows.values().toArray(Row[]::new)) {
            if (row.status().equals("CLAIMED")
                    && !row.nextAttemptAt().isAfter(now)
                    && (!row.expiresAt().isAfter(now) || row.attempts() >= maxAttempts)) {
                put(new Row(row.push(), "FAILED", row.attempts(), null, row.expiresAt(), row.sentAt()));
                closed++;
            }
        }
        return closed;
    }

    @Override
    public synchronized void forgetFinishedBefore(Instant threshold) {
        rows.values()
                .removeIf(row -> row.sentAt().isBefore(threshold)
                        && (!row.status().equals("CLAIMED") || row.expiresAt().isBefore(threshold)));
    }

    /** 이 사람·이 열쇠의 줄. 없으면 비어 있다. */
    public synchronized Optional<Row> row(UUID userId, NotificationKey key) {
        return Optional.ofNullable(rows.get(id(userId, key)));
    }

    /** 표를 끊은 줄 수. */
    public synchronized int size() {
        return rows.size();
    }

    private void put(Row row) {
        rows.put(id(row.push().userId(), row.push().key()), row);
    }
}
