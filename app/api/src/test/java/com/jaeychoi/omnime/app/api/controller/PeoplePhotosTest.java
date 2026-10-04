package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetReadUrl;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.asset.StubAssetStorage;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/** 사람 줄의 사진은 한 번에 묻는다 — 줄마다 자산을 읽거나 서명하지 않는다. 탈퇴한 사람과 사진이 없는 사람은 빠진다. */
class PeoplePhotosTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final StubAssetStorage storage = new StubAssetStorage();
    private final PeoplePhotos photos =
            new PeoplePhotos(users, new GetAssetReadUrl(assets, storage, new InMemoryAssetReadUrlCache()));

    @Test
    void readsEveryonesPhotoInOneGoAndReusesSignedUrls() {
        User amy = withPhoto("현우");
        User ben = withPhoto("서연");
        User noPhoto = users.save(User.create("민지", ZoneId.of("Asia/Seoul")));
        User withdrawn = withPhoto("떠난이");
        users.softDeleteById(withdrawn.id(), Instant.parse("2026-10-05T00:00:00Z"));
        List<UUID> people = List.of(amy.id(), ben.id(), noPhoto.id(), withdrawn.id());

        Map<UUID, AssetReadUrl> first = photos.of(people);

        assertThat(first).containsOnlyKeys(amy.id(), ben.id());
        assertThat(assets.findAllByIdInCalls()).as("자산은 질의 한 번").isEqualTo(1);
        assertThat(storage.signatureCount()).as("사진마다 한 번만 서명").isEqualTo(2);

        Map<UUID, AssetReadUrl> second = photos.of(people);

        assertThat(second.get(amy.id()).url())
                .as("같은 사진은 같은 주소")
                .isEqualTo(first.get(amy.id()).url());
        assertThat(storage.signatureCount()).as("두 번째는 전부 캐시에서").isEqualTo(2);
    }

    @Test
    void asksNothingForNobody() {
        assertThat(photos.of(List.of())).isEmpty();
        assertThat(assets.findAllByIdInCalls()).isZero();
    }

    private User withPhoto(String nickname) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        UUID id = UUID.randomUUID();
        assets.save(Asset.pending(id, user.id(), AssetType.IMAGE, user.id() + "/" + id + ".jpg", "image/jpeg", 2048)
                .markUploaded());
        return users.save(user.withProfilePhoto(id));
    }
}
