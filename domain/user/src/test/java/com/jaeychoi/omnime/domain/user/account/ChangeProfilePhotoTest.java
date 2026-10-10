package com.jaeychoi.omnime.domain.user.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

class ChangeProfilePhotoTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final FakeProfilePhotoAssets photos = new FakeProfilePhotoAssets();
    private final ChangeProfilePhoto changeProfilePhoto = new ChangeProfilePhoto(users, photos);
    private final User me = users.save(User.create("재용", ZoneId.of("Asia/Seoul")));

    @Test
    void setsMyUploadedPhotoAsTheProfilePhoto() {
        UUID photo = photos.uploaded(me.id(), "me/a.jpg");

        UserProfile profile = changeProfilePhoto.change(me.id(), "me/a.jpg");

        assertThat(profile.user().profilePhotoAssetId()).isEqualTo(photo);
        assertThat(users.findById(me.id()).orElseThrow().profilePhotoAssetId()).isEqualTo(photo);
        assertThat(photos.deleted()).isEmpty();
    }

    @Test
    void replacingDeletesThePreviousPhoto() {
        UUID first = photos.uploaded(me.id(), "me/a.jpg");
        UUID second = photos.uploaded(me.id(), "me/b.jpg");
        changeProfilePhoto.change(me.id(), "me/a.jpg");

        changeProfilePhoto.change(me.id(), "me/b.jpg");

        assertThat(users.findById(me.id()).orElseThrow().profilePhotoAssetId()).isEqualTo(second);
        assertThat(photos.deleted()).containsExactly(first);
    }

    /** 지금 쓰는 사진을 다시 고르면 지우지 않는다 — 지웠다가는 방금 고른 사진이 사라진다. */
    @Test
    void choosingTheCurrentPhotoAgainDeletesNothing() {
        UUID photo = photos.uploaded(me.id(), "me/a.jpg");
        changeProfilePhoto.change(me.id(), "me/a.jpg");
        int writes = users.saveCount();

        changeProfilePhoto.change(me.id(), "me/a.jpg");

        assertThat(users.findById(me.id()).orElseThrow().profilePhotoAssetId()).isEqualTo(photo);
        assertThat(photos.deleted()).isEmpty();
        assertThat(users.saveCount()).isEqualTo(writes);
    }

    @Test
    void rejectsAPhotoSomeoneElseUploaded() {
        User other = users.save(User.create("민수", ZoneId.of("Asia/Seoul")));
        photos.uploaded(other.id(), "other/a.jpg");

        assertThatThrownBy(() -> changeProfilePhoto.change(me.id(), "other/a.jpg"))
                .isInstanceOf(ProfilePhotoNotFoundException.class);
        assertThat(users.findById(me.id()).orElseThrow().profilePhotoAssetId()).isNull();
    }

    @Test
    void rejectsAnUnknownObjectKey() {
        assertThatThrownBy(() -> changeProfilePhoto.change(me.id(), "me/missing.jpg"))
                .isInstanceOf(ProfilePhotoNotFoundException.class);
    }

    @Test
    void clearingRemovesAndDeletesThePhoto() {
        UUID photo = photos.uploaded(me.id(), "me/a.jpg");
        changeProfilePhoto.change(me.id(), "me/a.jpg");

        changeProfilePhoto.clear(me.id());

        assertThat(users.findById(me.id()).orElseThrow().profilePhotoAssetId()).isNull();
        assertThat(photos.deleted()).containsExactly(photo);
    }

    @Test
    void clearingWithoutAPhotoDoesNothing() {
        changeProfilePhoto.clear(me.id());

        assertThat(photos.deleted()).isEmpty();
        assertThat(users.findById(me.id()).orElseThrow().profilePhotoAssetId()).isNull();
    }

    /** 새 사진은 이미 저장됐다. 옛 파일은 계정을 지울 때 함께 지워진다. */
    @Test
    void replacingSucceedsEvenWhenThePreviousPhotoCannotBeDeleted() {
        photos.uploaded(me.id(), "me/a.jpg");
        UUID second = photos.uploaded(me.id(), "me/b.jpg");
        changeProfilePhoto.change(me.id(), "me/a.jpg");
        photos.failDeletes();

        UserProfile profile = changeProfilePhoto.change(me.id(), "me/b.jpg");

        assertThat(profile.user().profilePhotoAssetId()).isEqualTo(second);
    }

    /** 탈퇴하는 순간 남에게 사진이 보이지 않고, 복구하면 다시 보인다. */
    @Test
    void aWithdrawnPersonsPhotoIsHiddenUntilTheAccountIsRestored() {
        UUID photo = photos.uploaded(me.id(), "me/a.jpg");
        changeProfilePhoto.change(me.id(), "me/a.jpg");

        users.softDeleteById(me.id(), Instant.parse("2026-10-05T00:00:00Z"));

        assertThat(users.profilePhotosOf(List.of(me.id()))).isEmpty();
        assertThat(photos.deleted()).isEmpty();

        users.restore(me.id(), Instant.now());

        assertThat(users.profilePhotosOf(List.of(me.id()))).containsEntry(me.id(), photo);
    }
}
