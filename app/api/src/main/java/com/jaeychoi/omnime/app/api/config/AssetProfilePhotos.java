package com.jaeychoi.omnime.app.api.config;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.DeleteAsset;
import com.jaeychoi.omnime.domain.user.account.ProfilePhotoAssets;

import lombok.RequiredArgsConstructor;

/**
 * 프로필 사진을 자산으로 잇는다. 받는 규칙은 모임 대표 사진과 같다 — 내가 올린 사진(IMAGE)의 객체 키만 받는다. 지우기는 저장소의
 * 파일과 자산 행을 함께 지운다.
 */
@RequiredArgsConstructor
final class AssetProfilePhotos implements ProfilePhotoAssets {

    private final AssetRepository assets;
    private final DeleteAsset deleteAsset;

    @Override
    public Optional<UUID> imageOf(UUID userId, String objectKey) {
        return assets.findByObjectKeyAndUserId(objectKey, userId)
                .filter(asset -> asset.type() == AssetType.IMAGE)
                .map(Asset::id);
    }

    @Override
    public void delete(UUID userId, UUID assetId) {
        deleteAsset.delete(userId, assetId);
    }
}
