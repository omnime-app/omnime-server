package com.jaeychoi.omnime.app.api.controller;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.TeamProperties;
import com.jaeychoi.omnime.domain.asset.AssetNotFoundException;
import com.jaeychoi.omnime.domain.asset.AssetReadUrl;
import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;

import lombok.RequiredArgsConstructor;

/**
 * 모임 응답이 다른 도메인에서 빌려 오는 것 — 사진, 이름·프로필 사진, 초대 주소. 모임 도메인은 자산도 사용자도 모르므로 컨트롤러 셋이 이것을
 * 함께 쓴다.
 *
 * <p><b>사진은 서버가 만든 만료 주소로 낸다.</b> 모임 사진은 모임장이 올린 비공개 자산이라 멤버은 그 자산을 직접 읽을 수 없다.
 * 멤버인지는 모임 유스케이스가 이미 가렸으므로 여기서는 소유자를 보지 않고 서명한다.
 */
@Component
@RequiredArgsConstructor
class TeamLookups {

    private final AssetRepository assets;
    private final GetAssetReadUrl assetReadUrls;
    private final ScheduleMembers names;
    private final TeamProperties properties;
    private final PeoplePhotos photos;

    /**
     * 올린 사진의 객체 키({@code POST /v1/assets/upload-url}의 {@code objectKey})를 자산 id로 바꾼다. 키는 요청 본문에 실려
     * 오는 값이라 <b>내 자산인지</b>를 함께 본다.
     *
     * @throws AssetNotFoundException 내 사진이 아니거나 없다(404)
     */
    UUID imageAssetIdOf(UUID userId, String objectKey) {
        return assets.findByObjectKeyAndUserId(objectKey, userId)
                .filter(asset -> asset.type() == AssetType.IMAGE)
                .orElseThrow(AssetNotFoundException::byObjectKey)
                .id();
    }

    /** 사진의 읽기 주소. 사진이 없거나 지워졌으면 비어 있다. */
    Optional<AssetReadUrl> imageOf(UUID imageAssetId) {
        return imageAssetId == null ? Optional.empty() : assetReadUrls.byIdWithoutOwnerCheck(imageAssetId);
    }

    /** 닉네임. 익명화된 사람(탈퇴 뒤 30일)은 빠진다. */
    Map<UUID, String> namesOf(Collection<UUID> userIds) {
        return names.nicknamesOf(userIds);
    }

    /** 프로필 사진. 사진이 없거나 탈퇴한 사람은 빠진다. 한 번에 묻는다. */
    Map<UUID, AssetReadUrl> photosOf(Collection<UUID> userIds) {
        return photos.of(userIds);
    }

    String inviteUrlOf(String token) {
        return properties.urlOf(token);
    }
}
