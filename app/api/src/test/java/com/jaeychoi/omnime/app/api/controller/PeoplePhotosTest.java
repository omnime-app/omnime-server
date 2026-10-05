package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.asset.StubAssetStorage;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/** 사람 줄의 사진은 한 번에 묻는다 — 줄마다 자산을 읽지 않고, 공개 주소라 서명하지 않는다. 탈퇴한 사람과 사진이 없는 사람은 빠진다. */
class PeoplePhotosTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final StubAssetStorage storage = new StubAssetStorage();
    private final PeoplePhotos photos =
            new PeoplePhotos(users, new GetAssetReadUrl(assets, storage, new InMemoryAssetReadUrlCache()));

    @Test
    void readsEveryonesPublicPhotoUrlInOneGo() {
        User amy = withPhoto("현우");
        User ben = withPhoto("서연");
        User noPhoto = users.save(User.create("민지", ZoneId.of("Asia/Seoul")));
        User withdrawn = withPhoto("떠난이");
        users.softDeleteById(withdrawn.id(), Instant.parse("2026-10-05T00:00:00Z"));
        List<UUID> people = List.of(amy.id(), ben.id(), noPhoto.id(), withdrawn.id());

        Map<UUID, String> urls = photos.of(people);

        assertThat(urls).containsOnlyKeys(amy.id(), ben.id());
        assertThat(urls.get(amy.id()))
                .as("만료 없는 공개 주소")
                .isEqualTo(StubAssetStorage.PUBLIC_BASE_URL + "/public/" + amy.id() + "/" + amy.profilePhotoAssetId()
                        + ".jpg");
        assertThat(assets.findAllByIdInCalls()).as("자산은 질의 한 번").isEqualTo(1);
        assertThat(storage.signatureCount()).as("공개 주소는 서명하지 않는다").isZero();
        assertThat(photos.ofAsset(amy.profilePhotoAssetId())).hasValue(urls.get(amy.id()));
    }

    /** 공개 버킷에 없는 사진(비공개 IMAGE)은 공개 주소가 없으니 내지 않는다 — 서명 주소를 대신 내주지 않는다. */
    @Test
    void leavesOutAPhotoThatIsNotPublic() {
        User user = User.create("옛사진", ZoneId.of("Asia/Seoul"));
        UUID id = UUID.randomUUID();
        assets.save(Asset.pending(id, user.id(), AssetType.IMAGE, user.id() + "/" + id + ".jpg", "image/jpeg", 2048)
                .markUploaded());
        users.save(user.withProfilePhoto(id));

        assertThat(photos.of(List.of(user.id()))).isEmpty();
        assertThat(photos.ofAsset(id)).isEmpty();
    }

    @Test
    void asksNothingForNobody() {
        assertThat(photos.of(List.of())).isEmpty();
        assertThat(assets.findAllByIdInCalls()).isZero();
    }

    private User withPhoto(String nickname) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        UUID id = UUID.randomUUID();
        assets.save(Asset.pending(
                        id,
                        user.id(),
                        AssetType.PROFILE_PHOTO,
                        "public/" + user.id() + "/" + id + ".jpg",
                        "image/jpeg",
                        2048)
                .markUploaded());
        return users.save(user.withProfilePhoto(id));
    }
}
