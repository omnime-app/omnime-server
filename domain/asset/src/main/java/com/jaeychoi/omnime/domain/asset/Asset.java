package com.jaeychoi.omnime.domain.asset;

import java.util.UUID;

public record Asset(
        UUID id, UUID ownerId, AssetType type, String objectKey, String mimeType, long sizeBytes, AssetStatus status) {

    /** presigned URL 발급 시점에 만드는 초기 상태다. 업로드 여부는 아직 확인되지 않았다. */
    public static Asset pending(
            UUID id, UUID ownerId, AssetType type, String objectKey, String mimeType, long sizeBytes) {
        return new Asset(id, ownerId, type, objectKey, mimeType, sizeBytes, AssetStatus.PENDING);
    }

    /** 업로드 완료 통보를 받았을 때 호출한다. */
    public Asset markUploaded() {
        return new Asset(id, ownerId, type, objectKey, mimeType, sizeBytes, AssetStatus.UPLOADED);
    }
}
