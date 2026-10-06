package com.jaeychoi.omnime.app.api.controller;

import java.net.URI;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.user.account.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * 사람 줄에 싣는 프로필 사진. 사용자 도메인은 자산을 모르고 자산 도메인은 사람을 모르므로 둘을 여기서 잇는다.
 *
 * <p><b>로그인한 누구나 본다</b>(기획 2026-10-04). 사진은 공개 버킷에 놓이고(2026-10-05 결정) 주소는 만료가 없는 공개 주소다 —
 * 사용자가 보이려고 고른 사진이라 서명도, 만료 시각도, 읽기 주소 캐시도 없다. <b>탈퇴한 사람은 사진이 없다</b> — 유예 중이어도
 * 탈퇴하는 순간 빠진다.
 *
 * <p><b>한 응답에 사진이 여럿이어도 한 번에 묻는다</b> — 사용자 질의 하나, 자산 질의 하나.
 */
@Component
@RequiredArgsConstructor
class PeoplePhotos {

    private final UserRepository users;
    private final GetAssetReadUrl assetReadUrls;

    /** 사람마다 사진의 공개 주소. 사진이 없거나 탈퇴한 사람은 빠진다. */
    Map<UUID, String> of(Collection<UUID> userIds) {
        Map<UUID, String> byUser = new HashMap<>();
        if (userIds.isEmpty()) {
            return byUser;
        }
        Map<UUID, UUID> photoOf = users.profilePhotosOf(List.copyOf(userIds));
        Map<UUID, URI> urls = assetReadUrls.publicUrlsOf(List.copyOf(photoOf.values()));
        photoOf.forEach((userId, assetId) -> {
            URI url = urls.get(assetId);
            if (url != null) {
                byUser.put(userId, url.toString());
            }
        });
        return byUser;
    }

    /** 사진 하나의 공개 주소 — 내 프로필. 사진이 없거나 지워졌으면 비어 있다. */
    Optional<String> ofAsset(UUID assetId) {
        return assetId == null
                ? Optional.empty()
                : Optional.ofNullable(
                                assetReadUrls.publicUrlsOf(List.of(assetId)).get(assetId))
                        .map(URI::toString);
    }

    /** {@link #of}가 낸 것에서 한 사람의 주소. 사람이 없거나({@code null}) 사진이 없으면 비어 있다. */
    static String urlOf(Map<UUID, String> photos, UUID userId) {
        return userId == null ? null : photos.get(userId);
    }
}
