package com.jaeychoi.omnime.domain.billing.purchase;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 받아 둔 거래의 인메모리 대역. 거래 ID가 같으면 덮어쓴다 — 저장소의 유일 키와 같다. */
public class InMemoryStorePurchases implements StorePurchaseRepository {

    private final Map<String, StorePurchase> byTransactionId = new LinkedHashMap<>();

    @Override
    public Optional<StorePurchase> save(StorePurchase purchase) {
        byTransactionId.put(purchase.transactionId(), purchase);
        return Optional.of(purchase);
    }

    @Override
    public Optional<StorePurchase> findByTransactionId(String transactionId) {
        return Optional.ofNullable(byTransactionId.get(transactionId));
    }

    @Override
    public Optional<UUID> findOwnerOfOriginalTransaction(String originalTransactionId) {
        return byTransactionId.values().stream()
                .filter(purchase -> purchase.originalTransactionId().equals(originalTransactionId))
                .map(StorePurchase::userId)
                .findFirst();
    }

    @Override
    public List<StorePurchase> findAllByUserId(UUID userId) {
        return new ArrayList<>(byTransactionId.values().stream()
                .filter(purchase -> purchase.userId().equals(userId))
                .toList());
    }

    public int count() {
        return byTransactionId.size();
    }
}
