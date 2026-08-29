package com.jaeychoi.omnime.domain.asset;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class InMemoryAssetRepository implements AssetRepository {

    private final Map<UUID, Asset> stored = new ConcurrentHashMap<>();

    @Override
    public Asset save(Asset asset) {
        stored.put(asset.id(), asset);
        return asset;
    }

    @Override
    public Optional<Asset> findByIdAndUserId(UUID id, UUID userId) {
        return Optional.ofNullable(stored.get(id))
                .filter(asset -> asset.ownerId().equals(userId));
    }
}
