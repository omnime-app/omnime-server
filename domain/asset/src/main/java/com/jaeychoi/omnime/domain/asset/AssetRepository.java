package com.jaeychoi.omnime.domain.asset;

import java.util.Optional;
import java.util.UUID;

public interface AssetRepository {

    Asset save(Asset asset);

    /** 소유자까지 함께 확인한다. 다른 사용자의 asset이면 빈 값이다. */
    Optional<Asset> findByIdAndUserId(UUID id, UUID userId);
}
