package com.jaeychoi.omnime.domain.asset;

import java.util.UUID;

public class CompleteAssetUpload {

    private final AssetRepository assets;
    private final AssetStorage storage;

    public CompleteAssetUpload(AssetRepository assets, AssetStorage storage) {
        this.assets = assets;
        this.storage = storage;
    }

    public CompletedAssetUpload complete(UUID userId, UUID assetId) {
        Asset asset = assets.findByIdAndUserId(assetId, userId).orElseThrow(() -> new AssetNotFoundException(assetId));
        Asset uploaded = assets.save(asset.markUploaded());
        return new CompletedAssetUpload(uploaded.id(), uploaded.status(), storage.publicUrl(uploaded.objectKey()));
    }
}
