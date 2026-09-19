package com.jaeychoi.omnime.domain.billing.purchase;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StorePurchaseRepository {

    /**
     * 거래 ID가 같으면 바뀔 수 있는 값만 덮는다. <b>주인이 이미 없는 계정이면 쓰지 않고 빈 값</b> — Apple 알림은
     * 탈퇴해 지워진 계정의 구독에 대해서도 온다.
     */
    Optional<StorePurchase> save(StorePurchase purchase);

    Optional<StorePurchase> findByTransactionId(String transactionId);

    /** 이 구독(original)을 이미 누가 갖고 있는지. 다른 계정으로 복원하는 것을 막는 데 쓴다. */
    Optional<UUID> findOwnerOfOriginalTransaction(String originalTransactionId);

    List<StorePurchase> findAllByUserId(UUID userId);
}
