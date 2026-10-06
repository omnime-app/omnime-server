package com.jaeychoi.omnime.domain.asset;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class InMemoryAssetRepository implements AssetRepository {

    private final Map<UUID, Asset> stored = new ConcurrentHashMap<>();
    private int findAllByIdInCalls;
    private final Set<UUID> referenced = ConcurrentHashMap.newKeySet();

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
    public List<Asset> findAllByIdIn(Collection<UUID> ids) {
        findAllByIdInCalls++;
        return ids.stream()
                .distinct()
                .map(this::findById)
                .flatMap(Optional::stream)
                .toList();
    }

    @Override
    public boolean isReferenced(UUID id) {
        return referenced.contains(id);
    }

    /** 다른 자리(모임 사진 등)가 이 자산을 가리키는 것으로 둔다. */
    public void markReferenced(UUID id) {
        referenced.add(id);
    }

    @Override
    public void deleteById(UUID id) {
        stored.remove(id);
    }

    /** 여러 건 읽기를 몇 번 했는지. 목록이 줄마다 질의하지 않는지를 보는 시험이 쓴다. */
    public int findAllByIdInCalls() {
        return findAllByIdInCalls;
    }

    @Override
    public List<Asset> findAllByUserId(UUID userId) {
        return stored.values().stream()
                .filter(asset -> asset.ownerId().equals(userId))
                .toList();
    }
}
