package com.jaeychoi.omnime.app.api.controller;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.asset.AssetReadUrl;

/**
 * 사람 줄 하나의 사진 칸 두 개 — 주소와 그 주소가 죽는 때. 사진이 없거나 탈퇴한 사람이면 둘 다 비어 있다.
 *
 * @param url 만료되는 읽기 주소
 * @param expiresAt {@code url}을 쓸 수 있는 마지막 때
 */
record PersonPhoto(String url, OffsetDateTime expiresAt) {

    private static final PersonPhoto NONE = new PersonPhoto(null, null);

    static PersonPhoto of(Map<UUID, AssetReadUrl> photos, UUID userId) {
        AssetReadUrl photo = userId == null ? null : photos.get(userId);
        return photo == null
                ? NONE
                : new PersonPhoto(
                        photo.url().toString(),
                        photo.expiresAt() == null ? null : photo.expiresAt().atOffset(ZoneOffset.UTC));
    }
}
