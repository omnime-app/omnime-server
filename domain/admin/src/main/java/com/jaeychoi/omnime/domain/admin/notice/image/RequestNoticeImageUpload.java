package com.jaeychoi.omnime.domain.admin.notice.image;

import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;

/**
 * 공지 사진을 올릴 자리를 준다. 사진은 관리자 브라우저가 저장소에 바로 올리고, 다 올렸으면 {@link CompleteNoticeImageUpload}를 부른다.
 *
 * <p>HEIC는 받지 않는다. 관리자 페이지가 올리기 전에 JPEG로 바꾼다 — 브라우저마다 HEIC를 열 수 있는지가 달라 저장소에 HEIC가 있으면
 * 관리자 화면에서 깨져 보인다.
 */
@RequiredArgsConstructor
public class RequestNoticeImageUpload {

    /** 프로필 사진과 같은 선. 관리자 페이지가 긴 변 1600px로 줄여 올리므로 실제로는 훨씬 작다. */
    public static final long MAX_SIZE_BYTES = 10L * 1024 * 1024;

    /** 공개 버킷 안에서 공지 사진이 놓이는 자리. 키만 보고도 공개된 공지 사진인 줄 알 수 있다. */
    public static final String OBJECT_KEY_PREFIX = "public/notices/";

    private static final Map<String, String> EXTENSIONS_BY_MIME_TYPE =
            Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

    private final NoticeImageRepository images;
    private final NoticeImageStorage storage;

    public RequestedNoticeImageUpload request(UUID adminId, String mimeType, long sizeBytes, int width, int height) {
        String extension = EXTENSIONS_BY_MIME_TYPE.get(mimeType);
        if (extension == null) {
            throw new UnsupportedNoticeImageTypeException(mimeType);
        }
        if (sizeBytes <= 0 || sizeBytes > MAX_SIZE_BYTES) {
            throw new NoticeImageTooLargeException(sizeBytes);
        }

        UUID imageId = UuidV7.generate();
        // 키는 서버가 정한다. 올린 파일 이름은 경로 조작·충돌의 원인이라 쓰지 않는다. id가 무작위라 다음 사진의 주소를 짐작할 수 없다.
        String objectKey = OBJECT_KEY_PREFIX + imageId + "." + extension;
        images.insert(new NoticeImage(
                imageId,
                null,
                objectKey,
                storage.publicUrl(objectKey),
                mimeType,
                sizeBytes,
                width,
                height,
                NoticeImageStatus.PENDING,
                adminId,
                null));

        PresignedNoticeImageUpload presigned = storage.presignUpload(objectKey, mimeType, sizeBytes);
        return new RequestedNoticeImageUpload(imageId, presigned.uploadUrl(), presigned.expiresAt());
    }
}
