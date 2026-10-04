package com.jaeychoi.omnime.app.api.controller;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.asset.AssetReadUrl;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.user.account.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * 사람 줄에 싣는 프로필 사진. 사용자 도메인은 자산을 모르고 자산 도메인은 사람을 모르므로 둘을 여기서 잇는다.
 *
 * <p><b>로그인한 누구나 본다</b>(기획 2026-10-04) — 관계를 확인하지 않고 소유자를 보지 않은 채 서명한다. 사진이 실린 화면에 들어올
 * 자격은 각 유스케이스가 이미 가렸다. <b>탈퇴한 사람은 사진이 없다</b> — 유예 중이어도 탈퇴하는 순간 빠진다.
 *
 * <p><b>한 응답에 사진이 여럿이어도 한 번에 묻는다</b> — 사용자 질의 하나, 자산 질의 하나, 읽기 주소 캐시 한 번. 캐시에 없는 것만
 * 서명한다(서명은 네트워크를 타지 않는다).
 */
@Component
@RequiredArgsConstructor
class PeoplePhotos {

    private final UserRepository users;
    private final GetAssetReadUrl assetReadUrls;

    /** 사람마다 사진의 읽기 주소. 사진이 없거나 탈퇴한 사람은 빠진다. */
    Map<UUID, AssetReadUrl> of(Collection<UUID> userIds) {
        Map<UUID, AssetReadUrl> byUser = new HashMap<>();
        if (userIds.isEmpty()) {
            return byUser;
        }
        Map<UUID, UUID> photoOf = users.profilePhotosOf(List.copyOf(userIds));
        Map<UUID, AssetReadUrl> urls = assetReadUrls.byIdsWithoutOwnerCheck(List.copyOf(photoOf.values()));
        photoOf.forEach((userId, assetId) -> {
            AssetReadUrl url = urls.get(assetId);
            if (url != null) {
                byUser.put(userId, url);
            }
        });
        return byUser;
    }

    /** 사진 하나의 읽기 주소 — 내 프로필. 사진이 없거나 지워졌으면 비어 있다. */
    Optional<AssetReadUrl> ofAsset(UUID assetId) {
        return assetId == null ? Optional.empty() : assetReadUrls.byIdWithoutOwnerCheck(assetId);
    }
}
