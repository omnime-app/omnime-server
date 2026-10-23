package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;

import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageStorage;
import com.jaeychoi.omnime.domain.admin.notice.image.PresignedNoticeImageUpload;
import com.jaeychoi.omnime.domain.asset.AssetStorage;
import com.jaeychoi.omnime.domain.asset.AssetVisibility;
import com.jaeychoi.omnime.domain.asset.PresignedUpload;

import lombok.RequiredArgsConstructor;

/**
 * 공지 사진을 프로필 사진과 같은 공개 버킷에 둔다. 도메인끼리는 서로를 모르므로 {@code domain:admin}의 포트를 {@code domain:asset}의
 * 저장소로 잇는 일을 여기서 한다.
 */
@RequiredArgsConstructor
final class AssetBackedNoticeImageStorage implements NoticeImageStorage {

    private final AssetStorage storage;
    private final Duration uploadUrlTtl;

    @Override
    public PresignedNoticeImageUpload presignUpload(String objectKey, String mimeType, long sizeBytes) {
        PresignedUpload presigned =
                storage.presignedUpload(objectKey, mimeType, sizeBytes, uploadUrlTtl, AssetVisibility.PUBLIC);
        return new PresignedNoticeImageUpload(presigned.uploadUrl(), presigned.expiresAt());
    }

    @Override
    public String publicUrl(String objectKey) {
        return storage.presignedRead(objectKey, AssetVisibility.PUBLIC).url().toString();
    }

    @Override
    public void delete(String objectKey) {
        storage.delete(objectKey, AssetVisibility.PUBLIC);
    }
}
