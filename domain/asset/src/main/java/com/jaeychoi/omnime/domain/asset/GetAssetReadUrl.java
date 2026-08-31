package com.jaeychoi.omnime.domain.asset;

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
        PresignedRead read = readUrls.find(asset.objectKey())
                .orElseGet(() -> readUrls.putIfAbsent(
                        asset.objectKey(),
                        storage.presignedRead(asset.objectKey(), asset.type().visibility())));
        return new AssetReadUrl(asset.id(), read.url(), read.expiresAt());
    }
}
