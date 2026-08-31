package com.jaeychoi.omnime.domain.asset;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class CompleteAssetUpload {

    private final AssetRepository assets;
    private final AssetStorage storage;

    public CompletedAssetUpload complete(UUID userId, UUID assetId) {
        Asset asset = assets.findByIdAndUserId(assetId, userId).orElseThrow(() -> new AssetNotFoundException(assetId));
        Asset uploaded = assets.save(asset.markUploaded());
        return new CompletedAssetUpload(
                uploaded.id(),
                uploaded.status(),
                storage.presignedRead(uploaded.objectKey(), uploaded.type().visibility())
                        .url());
    }
}
