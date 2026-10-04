package com.jaeychoi.omnime.domain.asset;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 업로드한 자산을 실제로 내려받을 수 있는 주소를 내준다. AI가 사진에서 만든 일정의 "원본 보기"가
 * 이 주소로 그려진다.
 *
 * <p><b>presigned URL은 그 자체가 자격 증명이다.</b> 주소를 쥔 사람은 만료 전까지 인증 없이 객체를
 * 가져갈 수 있다. 그래서 소유 확인이 이 유스케이스에서 가장 중요한 부분이고, 사용자는 JWT의
 * {@code sub}에서만 온다 — 파라미터로 받으면 남의 자산 주소를 발급받을 수 있다. 남의 것이면
 * 403이 아니라 {@link AssetNotFoundException}으로 존재 여부까지 감춘다.
 *
 * <p>같은 객체를 다시 물으면 캐시된 창 안에서는 <b>같은 주소</b>가 나온다. 이유는
 * {@link AssetReadUrlCache}에 적어 뒀다 — 서명 비용이 아니라 주소의 안정성 때문이다.
 */
@RequiredArgsConstructor
public class GetAssetReadUrl {

    private final AssetRepository assets;
    private final AssetStorage storage;
    private final AssetReadUrlCache readUrls;

    public AssetReadUrl byIdForUser(UUID userId, UUID assetId) {
        Asset asset = assets.findByIdAndUserId(assetId, userId).orElseThrow(() -> new AssetNotFoundException(assetId));
        return readUrlOf(asset);
    }

    /**
     * 소유자를 보지 않고 읽기 주소를 낸다. <b>읽는 사람이 그 자산을 볼 자격을 부르는 쪽이 이미 확인한 자리에서만 쓴다</b> — 모임
     * 사진은 모임장이 올렸지만 멤버 모두가 본다. 멤버인지는 모임 쪽이 가린 뒤에 여기를 부른다.
     *
     * @return 자산이 지워졌으면(올린 사람의 탈퇴 등) 비어 있다 — 사진 하나 때문에 화면 전체가 실패하지 않게
     */
    public Optional<AssetReadUrl> byIdWithoutOwnerCheck(UUID assetId) {
        return assets.findById(assetId).map(this::readUrlOf);
    }

    /**
     * {@link #byIdWithoutOwnerCheck}를 여러 건에 한 번에 한다 — 자산은 질의 하나, 캐시는 한 번에 묻고, 캐시에 없는 것만 서명해 넣는다.
     * 사람 목록의 프로필 사진처럼 한 응답에 사진이 여럿일 때 쓴다.
     *
     * @return 자산 id → 읽기 주소. 지워진 자산은 빠진다
     */
    public Map<UUID, AssetReadUrl> byIdsWithoutOwnerCheck(Collection<UUID> assetIds) {
        Map<UUID, AssetReadUrl> urls = new HashMap<>();
        if (assetIds.isEmpty()) {
            return urls;
        }
        List<Asset> found = assets.findAllByIdIn(assetIds);
        Map<String, PresignedRead> cached =
                readUrls.findAll(found.stream().map(Asset::objectKey).distinct().toList());
        for (Asset asset : found) {
            PresignedRead read = cached.get(asset.objectKey());
            if (read == null) {
                read = readUrls.putIfAbsent(
                        asset.objectKey(),
                        storage.presignedRead(asset.objectKey(), asset.type().visibility()));
            }
            urls.put(asset.id(), new AssetReadUrl(asset.id(), read.url(), read.expiresAt()));
        }
        return urls;
    }

    private AssetReadUrl readUrlOf(Asset asset) {
        PresignedRead read = readUrls.find(asset.objectKey())
                .orElseGet(() -> readUrls.putIfAbsent(
                        asset.objectKey(),
                        storage.presignedRead(asset.objectKey(), asset.type().visibility())));
        return new AssetReadUrl(asset.id(), read.url(), read.expiresAt());
    }
}
