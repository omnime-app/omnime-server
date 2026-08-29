package com.jaeychoi.omnime.domain.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class CompleteAssetUploadTest {

    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final CompleteAssetUpload completeAssetUpload = new CompleteAssetUpload(assets, new StubAssetStorage());

    @Test
    void marksThePendingAssetAsUploaded() {
        UUID userId = UUID.randomUUID();
        Asset pending =
                Asset.pending(UUID.randomUUID(), userId, AssetType.IMAGE, userId + "/asset.jpg", "image/jpeg", 1024);
        assets.save(pending);

        CompletedAssetUpload result = completeAssetUpload.complete(userId, pending.id());

        assertThat(result.assetId()).isEqualTo(pending.id());
        assertThat(result.status()).isEqualTo(AssetStatus.UPLOADED);
        assertThat(assets.findByIdAndUserId(pending.id(), userId).orElseThrow().status())
                .isEqualTo(AssetStatus.UPLOADED);
    }

    /** 다른 사용자의 asset을 완료 처리하려는 시도는 403이 아니라 404여야 한다. */
    @Test
    void treatsAnotherUsersAssetAsNotFound() {
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        Asset pending =
                Asset.pending(UUID.randomUUID(), owner, AssetType.IMAGE, owner + "/asset.jpg", "image/jpeg", 1024);
        assets.save(pending);

        assertThatThrownBy(() -> completeAssetUpload.complete(stranger, pending.id()))
                .isInstanceOf(AssetNotFoundException.class);
    }

    @Test
    void treatsAMissingAssetAsNotFound() {
        assertThatThrownBy(() -> completeAssetUpload.complete(UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(AssetNotFoundException.class);
    }
}
