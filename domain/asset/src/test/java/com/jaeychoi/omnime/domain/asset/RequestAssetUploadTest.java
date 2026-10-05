package com.jaeychoi.omnime.domain.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class RequestAssetUploadTest {

    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final RequestAssetUpload requestAssetUpload =
            new RequestAssetUpload(assets, new StubAssetStorage(), Duration.ofMinutes(10));

    @Test
    void rejectsAMimeTypeNotAllowedForTheAssetType() {
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> requestAssetUpload.requestUpload(userId, AssetType.IMAGE, "application/pdf", 1024))
                .isInstanceOf(UnsupportedAssetMimeTypeException.class);
    }

    @Test
    void rejectsAudioMimeTypesBecauseVoiceUploadWasNeverImplemented() {
        UUID userId = UUID.randomUUID();

        // 음성 업로드는 구현된 적이 없고 개인정보처리방침에서도 빠졌다. 허용 목록에서 지운 것이
        // 다시 살아나지 않도록 고정한다.
        assertThatThrownBy(() -> requestAssetUpload.requestUpload(userId, AssetType.IMAGE, "audio/m4a", 1024))
                .isInstanceOf(UnsupportedAssetMimeTypeException.class);
    }

    @Test
    void rejectsASizeAboveTheAssetTypeLimit() {
        UUID userId = UUID.randomUUID();
        long overLimit = AssetType.IMAGE.maxSizeBytes() + 1;

        assertThatThrownBy(() -> requestAssetUpload.requestUpload(userId, AssetType.IMAGE, "image/jpeg", overLimit))
                .isInstanceOf(AssetSizeLimitExceededException.class);
    }

    @Test
    void rejectsANonPositiveSize() {
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> requestAssetUpload.requestUpload(userId, AssetType.IMAGE, "image/jpeg", 0))
                .isInstanceOf(AssetSizeLimitExceededException.class);
    }

    @Test
    void buildsTheObjectKeyFromServerGeneratedIdsOnly() {
        UUID userId = UUID.randomUUID();
        String clientSuppliedFileName = "../../etc/passwd";

        // 클라이언트는 파일명을 보낼 방법이 없다 — 요청에 mimeType/sizeBytes만 있다. object key가
        // {userId}/{assetId}.{ext} 형태로 서버가 생성한 값만 담고 있는지를 확인한다.
        RequestedAssetUpload result = requestAssetUpload.requestUpload(userId, AssetType.IMAGE, "image/jpeg", 1024);

        assertThat(result.objectKey()).startsWith(userId + "/").endsWith(".jpg").doesNotContain(clientSuppliedFileName);
        assertThat(result.objectKey()).isEqualTo(userId + "/" + result.assetId() + ".jpg");
    }

    /** 프로필 사진은 공개 버킷에 놓이고 키가 {@code public/}으로 시작한다. 대화 스크린샷은 그대로 비공개다. */
    @Test
    void putsProfilePhotosUnderThePublicPrefixAndNothingElse() {
        UUID userId = UUID.randomUUID();

        RequestedAssetUpload photo =
                requestAssetUpload.requestUpload(userId, AssetType.PROFILE_PHOTO, "image/jpeg", 1024);

        assertThat(photo.objectKey()).isEqualTo("public/" + userId + "/" + photo.assetId() + ".jpg");
        assertThat(AssetType.PROFILE_PHOTO.visibility()).isEqualTo(AssetVisibility.PUBLIC);
        assertThat(AssetType.IMAGE.visibility()).isEqualTo(AssetVisibility.PRIVATE);
    }

    @Test
    void persistsThePendingAssetBeforeReturningTheUploadUrl() {
        UUID userId = UUID.randomUUID();

        RequestedAssetUpload result = requestAssetUpload.requestUpload(userId, AssetType.IMAGE, "image/png", 2048);

        Asset stored = assets.findByIdAndUserId(result.assetId(), userId).orElseThrow();
        assertThat(stored.status()).isEqualTo(AssetStatus.PENDING);
        assertThat(stored.objectKey()).isEqualTo(result.objectKey());
    }
}
