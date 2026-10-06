package com.jaeychoi.omnime.domain.asset;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class DeleteAssetTest {

    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final StubAssetStorage storage = new StubAssetStorage();
    private final DeleteAsset deleteAsset = new DeleteAsset(assets, storage);
    private final UUID owner = UUID.randomUUID();

    @Test
    void deletesTheFileAndTheRow() {
        Asset photo = assets.save(uploaded(owner));

        deleteAsset.delete(owner, photo.id());

        assertThat(storage.deletedObjectKeys()).containsExactly(photo.objectKey());
        assertThat(assets.findById(photo.id())).isEmpty();
    }

    @Test
    void leavesSomeoneElsesAssetAlone() {
        Asset theirs = assets.save(uploaded(UUID.randomUUID()));

        deleteAsset.delete(owner, theirs.id());

        assertThat(storage.deletedObjectKeys()).isEmpty();
        assertThat(assets.findById(theirs.id())).isPresent();
    }

    /** 같은 사진을 모임 대표 사진으로도 쓰고 있으면 지우지 않는다 — 연결만 끊긴 것이다. */
    @Test
    void keepsAnAssetThatSomethingElseStillPointsTo() {
        Asset shared = assets.save(uploaded(owner));
        assets.markReferenced(shared.id());

        deleteAsset.delete(owner, shared.id());

        assertThat(storage.deletedObjectKeys()).isEmpty();
        assertThat(assets.findById(shared.id())).isPresent();
    }

    @Test
    void deletingAMissingAssetIsNotAnError() {
        deleteAsset.delete(owner, UUID.randomUUID());

        assertThat(storage.deletedObjectKeys()).isEmpty();
    }

    private static Asset uploaded(UUID ownerId) {
        UUID id = UUID.randomUUID();
        return Asset.pending(id, ownerId, AssetType.IMAGE, ownerId + "/" + id + ".jpg", "image/jpeg", 2048)
                .markUploaded();
    }
}
