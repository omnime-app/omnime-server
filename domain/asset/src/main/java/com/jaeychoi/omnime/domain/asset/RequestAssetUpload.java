package com.jaeychoi.omnime.domain.asset;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

public class RequestAssetUpload {

    /** MIME 타입 -> 확장자. object key는 서버가 정하므로 클라이언트가 준 파일명을 쓰지 않는다. */
    private static final Map<String, String> EXTENSIONS_BY_MIME_TYPE = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/heic", "heic",
            "audio/m4a", "m4a",
            "audio/mpeg", "mp3",
            "audio/wav", "wav");

    private final AssetRepository assets;
    private final AssetStorage storage;
    private final Duration uploadUrlTtl;

    public RequestAssetUpload(AssetRepository assets, AssetStorage storage, Duration uploadUrlTtl) {
        this.assets = assets;
        this.storage = storage;
        this.uploadUrlTtl = uploadUrlTtl;
    }

    public RequestedAssetUpload requestUpload(UUID userId, AssetType type, String mimeType, long sizeBytes) {
        if (!type.supportsMimeType(mimeType)) {
            throw new UnsupportedAssetMimeTypeException(type, mimeType);
        }
        if (sizeBytes <= 0 || sizeBytes > type.maxSizeBytes()) {
            throw new AssetSizeLimitExceededException(type, sizeBytes);
        }

        UUID assetId = UUID.randomUUID();
        String objectKey = objectKeyFor(userId, assetId, mimeType);

        Asset asset = Asset.pending(assetId, userId, type, objectKey, mimeType, sizeBytes);
        assets.save(asset);

        PresignedUpload presigned = storage.presignedUpload(objectKey, mimeType, sizeBytes, uploadUrlTtl);
        return new RequestedAssetUpload(assetId, presigned.uploadUrl(), objectKey, presigned.expiresAt());
    }

    /** {@code {userId}/{assetId}.{ext}} 형태. 클라이언트가 준 파일명은 경로 조작·충돌의 원인이라 쓰지 않는다. */
    private static String objectKeyFor(UUID userId, UUID assetId, String mimeType) {
        String extension = EXTENSIONS_BY_MIME_TYPE.get(mimeType);
        return extension == null ? userId + "/" + assetId : userId + "/" + assetId + "." + extension;
    }
}
