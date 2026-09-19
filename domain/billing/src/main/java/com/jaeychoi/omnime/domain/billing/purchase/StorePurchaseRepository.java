package com.jaeychoi.omnime.domain.billing.purchase;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StorePurchaseRepository {

    StorePurchase save(StorePurchase purchase);

    Optional<StorePurchase> findByTransactionId(String transactionId);

    /** 이 구독(original)을 이미 누가 갖고 있는지. 다른 계정으로 복원하는 것을 막는 데 쓴다. */
    Optional<UUID> findOwnerOfOriginalTransaction(String originalTransactionId);

    List<StorePurchase> findAllByUserId(UUID userId);
}
