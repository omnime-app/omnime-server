package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetRepository;

final class JpaAssetRepository implements AssetRepository {

    private final AssetJpaRepository assets;

    JpaAssetRepository(AssetJpaRepository assets) {
        this.assets = assets;
    }

    @Override
    public Asset save(Asset asset) {
        return assets.save(AssetEntity.from(asset)).toDomain();
    }

    @Override
    public Optional<Asset> findByIdAndUserId(UUID id, UUID userId) {
        return assets.findByIdAndUserId(id, userId).map(AssetEntity::toDomain);
    }
}
