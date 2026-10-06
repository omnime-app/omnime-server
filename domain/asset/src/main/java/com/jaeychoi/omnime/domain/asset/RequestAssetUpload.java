package com.jaeychoi.omnime.domain.asset;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class RequestAssetUpload {

    /** MIME 타입 -> 확장자. object key는 서버가 정하므로 클라이언트가 준 파일명을 쓰지 않는다. */
    private static final Map<String, String> EXTENSIONS_BY_MIME_TYPE =
            Map.of("image/jpeg", "jpg", "image/png", "png", "image/heic", "heic");

    private static final String PUBLIC_PREFIX = "public/";

    private final AssetRepository assets;
    private final AssetStorage storage;
    private final Duration uploadUrlTtl;

    public RequestedAssetUpload requestUpload(UUID userId, AssetType type, String mimeType, long sizeBytes) {
        if (!type.supportsMimeType(mimeType)) {
            throw new UnsupportedAssetMimeTypeException(type, mimeType);
        }
        if (sizeBytes <= 0 || sizeBytes > type.maxSizeBytes()) {
            throw new AssetSizeLimitExceededException(type, sizeBytes);
        }

        UUID assetId = UUID.randomUUID();
        String objectKey = objectKeyFor(type.visibility(), userId, assetId, mimeType);

        Asset asset = Asset.pending(assetId, userId, type, objectKey, mimeType, sizeBytes);
        assets.save(asset);

        PresignedUpload presigned =
                storage.presignedUpload(objectKey, mimeType, sizeBytes, uploadUrlTtl, type.visibility());
        return new RequestedAssetUpload(assetId, presigned.uploadUrl(), objectKey, presigned.expiresAt());
    }

    /**
     * {@code {userId}/{assetId}.{ext}} 형태. 클라이언트가 준 파일명은 경로 조작·충돌의 원인이라 쓰지 않는다.
     *
     * <p>공개 자산은 앞에 {@code public/}을 붙인다. 버킷이 이미 갈라 두지만, 키만 보고도 공개된 파일인지 알 수 있게 한다.
     * {@code assetId}가 무작위라 주소를 알아도 다른 사람의 사진을 짐작할 수 없다.
     */
    private static String objectKeyFor(AssetVisibility visibility, UUID userId, UUID assetId, String mimeType) {
        String prefix = visibility == AssetVisibility.PUBLIC ? PUBLIC_PREFIX : "";
        String extension = EXTENSIONS_BY_MIME_TYPE.get(mimeType);
        String name = extension == null ? assetId.toString() : assetId + "." + extension;
        return prefix + userId + "/" + name;
    }
}
