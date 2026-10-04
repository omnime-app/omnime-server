package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;

@Entity
@Table(name = "users")
class UserEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String nickname;

    @Column(nullable = false)
    private String timezone;

    /** 프로필 사진 자산. 사진이 없으면 비어 있다. 자산이 지워지면 외래 키가 비운다. */
    @Column(name = "profile_photo_asset_id")
    private UUID profilePhotoAssetId;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    /**
     * 탈퇴 표시. 읽는 쪽이 이 값을 걸러야 하고, 쓰는 것은 네이티브 UPDATE 하나뿐이라
     * {@code updatable = false}다 — 엔티티를 저장하다 실수로 되살리는 일을 막는다.
     */
    @Column(name = "deleted_at", insertable = false, updatable = false)
    private OffsetDateTime deletedAt;

    /** 익명화 표시. 탈퇴 유예가 끝나 개인정보를 지운 시각이다. 이 값이 있으면 복구할 수 없다. */
    @Column(name = "anonymized_at", insertable = false, updatable = false)
    private OffsetDateTime anonymizedAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    protected UserEntity() {}

    private UserEntity(UUID id, String nickname, String timezone, UUID profilePhotoAssetId) {
        this.id = id;
        this.nickname = nickname;
        this.timezone = timezone;
        this.profilePhotoAssetId = profilePhotoAssetId;
    }

    static UserEntity from(User user) {
        return new UserEntity(
                user.id(), user.nickname().value(), user.timezone().getId(), user.profilePhotoAssetId());
    }

    User toDomain() {
        return new User(id, Nickname.of(nickname), ZoneId.of(timezone), profilePhotoAssetId);
    }

    Instant deletedAt() {
        return deletedAt == null ? null : deletedAt.toInstant();
    }
}
