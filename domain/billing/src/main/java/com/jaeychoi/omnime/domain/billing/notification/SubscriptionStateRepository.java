package com.jaeychoi.omnime.domain.billing.notification;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionStateRepository {

    /** 없으면 만들고, 있으면 {@code signedAt}이 더 새로울 때만 바꾼다. */
    void save(SubscriptionState state);

    Optional<SubscriptionState> find(String originalTransactionId);

    List<SubscriptionState> findAllByUserId(UUID userId);
}
