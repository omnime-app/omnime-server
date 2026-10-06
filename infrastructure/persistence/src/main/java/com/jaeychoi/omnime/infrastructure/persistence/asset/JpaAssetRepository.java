package com.jaeychoi.omnime.infrastructure.persistence.asset;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaAssetRepository implements AssetRepository {

    private final AssetJpaRepository assets;

    @Override
    public Asset save(Asset asset) {
        return assets.save(AssetEntity.from(asset)).toDomain();
    }

    @Override
    public Optional<Asset> findById(UUID id) {
        return assets.findById(id).map(AssetEntity::toDomain);
    }

    @Override
    public Optional<Asset> findByIdAndUserId(UUID id, UUID userId) {
        return assets.findByIdAndUserId(id, userId).map(AssetEntity::toDomain);
    }

    @Override
    public Optional<Asset> findByObjectKeyAndUserId(String objectKey, UUID userId) {
        return assets.findByObjectKeyAndUserId(objectKey, userId).map(AssetEntity::toDomain);
    }

    @Override
    public List<Asset> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return assets.findByIdInAndUserId(ids, userId).stream()
                .map(AssetEntity::toDomain)
                .toList();
    }

    @Override
    public List<Asset> findAllByIdIn(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return assets.findAllById(ids).stream().map(AssetEntity::toDomain).toList();
    }

    @Override
    public boolean isReferenced(UUID id) {
        return assets.isReferenced(id);
    }

    @Override
    public void deleteById(UUID id) {
        assets.deleteById(id);
    }

    @Override
    public List<Asset> findAllByUserId(UUID userId) {
        return assets.findByUserId(userId).stream().map(AssetEntity::toDomain).toList();
    }
}
