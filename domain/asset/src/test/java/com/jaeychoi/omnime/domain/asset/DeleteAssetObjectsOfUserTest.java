package com.jaeychoi.omnime.domain.asset;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class DeleteAssetObjectsOfUserTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final StubAssetStorage storage = new StubAssetStorage();
    private final DeleteAssetObjectsOfUser deleteAssetObjects = new DeleteAssetObjectsOfUser(assets, storage);

    @Test
    void deletesEveryObjectTheUserUploadedAndNothingElse() {
        Asset first = assets.save(image(USER_ID));
        Asset second = assets.save(image(USER_ID));
        Asset strangers = assets.save(image(UUID.randomUUID()));

        deleteAssetObjects.deleteAll(USER_ID);

        assertThat(storage.deletedObjectKeys())
                .containsExactlyInAnyOrder(first.objectKey(), second.objectKey())
                .doesNotContain(strangers.objectKey());
    }

    /** 행은 사용자 행과 함께 지워진다. 여기서 먼저 지우면 도중에 실패했을 때 남은 파일을 다시 찾을 수 없다. */
    @Test
    void leavesTheAssetRowsForTheAccountDeletionToRemove() {
        assets.save(image(USER_ID));

        deleteAssetObjects.deleteAll(USER_ID);

        assertThat(assets.findAllByUserId(USER_ID)).hasSize(1);
    }

    private static Asset image(UUID ownerId) {
        UUID id = UUID.randomUUID();
        return Asset.pending(id, ownerId, AssetType.IMAGE, ownerId + "/" + id + ".jpg", "image/jpeg", 2048);
    }
}
