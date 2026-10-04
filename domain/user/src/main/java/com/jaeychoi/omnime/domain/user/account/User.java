package com.jaeychoi.omnime.domain.user.account;

import java.time.ZoneId;
import java.util.UUID;

/**
 * @param profilePhotoAssetId 프로필 사진으로 고른 자산. 사진이 없으면 비어 있다({@code null})
 */
public record User(UUID id, Nickname nickname, ZoneId timezone, UUID profilePhotoAssetId) {

    /** 사진이 없는 사용자. 가입과 대부분의 시험이 이것으로 만든다. */
    public User(UUID id, Nickname nickname, ZoneId timezone) {
        this(id, nickname, timezone, null);
    }

    public static User create(String nickname, ZoneId timezone) {
        return new User(UUID.randomUUID(), Nickname.of(nickname), timezone);
    }

    public User withNickname(Nickname nickname) {
        return new User(id, nickname, timezone, profilePhotoAssetId);
    }

    public User withTimezone(ZoneId timezone) {
        return new User(id, nickname, timezone, profilePhotoAssetId);
    }

    /** @param assetId 새 사진. 비우면({@code null}) 사진을 뺀다 */
    public User withProfilePhoto(UUID assetId) {
        return new User(id, nickname, timezone, assetId);
    }
}
