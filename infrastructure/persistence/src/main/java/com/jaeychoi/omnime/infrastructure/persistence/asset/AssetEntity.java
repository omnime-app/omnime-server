package com.jaeychoi.omnime.infrastructure.persistence.asset;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetStatus;
import com.jaeychoi.omnime.domain.asset.AssetType;

/** {@code metadata} 컬럼은 이 어댑터가 아직 쓰지 않는다. DB 기본값({@code '{}'::jsonb})에 맡긴다. */
@Entity
@Table(name = "assets")
class AssetEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String type;

    @Column(name = "object_key", nullable = false)
    private String objectKey;

    @Column(name = "mime_type", nullable = false)
    private String mimeType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(nullable = false)
    private String status;

    protected AssetEntity() {}

    private AssetEntity(
            UUID id, UUID userId, String type, String objectKey, String mimeType, long sizeBytes, String status) {
        this.id = id;
        this.userId = userId;
        this.type = type;
        this.objectKey = objectKey;
        this.mimeType = mimeType;
        this.sizeBytes = sizeBytes;
        this.status = status;
    }

    static AssetEntity from(Asset asset) {
        return new AssetEntity(
                asset.id(),
                asset.ownerId(),
                asset.type().name(),
                asset.objectKey(),
                asset.mimeType(),
                asset.sizeBytes(),
                asset.status().name());
    }

    Asset toDomain() {
        return new Asset(
                id, userId, AssetType.valueOf(type), objectKey, mimeType, sizeBytes, AssetStatus.valueOf(status));
    }
}
