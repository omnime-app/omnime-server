package com.jaeychoi.omnime.domain.asset;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class InMemoryAssetRepository implements AssetRepository {

    private final Map<UUID, Asset> stored = new ConcurrentHashMap<>();

    @Override
    public Asset save(Asset asset) {
        stored.put(asset.id(), asset);
        return asset;
    }

    @Override
    public Optional<Asset> findById(UUID id) {
        return Optional.ofNullable(stored.get(id));
    }

    @Override
    public Optional<Asset> findByIdAndUserId(UUID id, UUID userId) {
        return Optional.ofNullable(stored.get(id))
                .filter(asset -> asset.ownerId().equals(userId));
    }

    @Override
    public Optional<Asset> findByObjectKeyAndUserId(String objectKey, UUID userId) {
        return stored.values().stream()
                .filter(asset ->
                        asset.objectKey().equals(objectKey) && asset.ownerId().equals(userId))
                .findFirst();
    }

    @Override
    public List<Asset> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId) {
        return ids.stream()
                .map(id -> findByIdAndUserId(id, userId))
                .flatMap(Optional::stream)
                .toList();
    }

    @Override
    public List<Asset> findAllByUserId(UUID userId) {
        return stored.values().stream()
                .filter(asset -> asset.ownerId().equals(userId))
                .toList();
    }
}
