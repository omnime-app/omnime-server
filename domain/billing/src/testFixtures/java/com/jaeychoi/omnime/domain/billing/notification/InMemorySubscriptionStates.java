package com.jaeychoi.omnime.domain.billing.notification;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 구독 상태의 인메모리 대역. 더 새로 서명된 것만 덮는다 — 저장소와 같다. */
public class InMemorySubscriptionStates implements SubscriptionStateRepository {

    private final Map<String, SubscriptionState> byOriginal = new LinkedHashMap<>();

    @Override
    public void save(SubscriptionState state) {
        SubscriptionState current = byOriginal.get(state.originalTransactionId());
        if (current != null
                && current.signedAt() != null
                && state.signedAt() != null
                && state.signedAt().isBefore(current.signedAt())) {
            return;
        }
        byOriginal.put(state.originalTransactionId(), state);
    }

    @Override
    public Optional<SubscriptionState> find(String originalTransactionId) {
        return Optional.ofNullable(byOriginal.get(originalTransactionId));
    }

    @Override
    public List<SubscriptionState> findAllByUserId(UUID userId) {
        return byOriginal.values().stream()
                .filter(state -> state.userId().equals(userId))
                .toList();
    }
}
