package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetStatus;
import com.jaeychoi.omnime.domain.asset.AssetType;

/**
 * AI가 무엇을 보고 이 일정을 만들었는지 — 그때 함께 올린 사진 한 장.
 *
 * <p><b>주소가 없다.</b> 목록에 실린 행마다 presigned URL을 발급하면 사용자가 스쳐 지나간 사진까지
 * 전부 서명해 나눠 주는 셈이 된다. 여기 있는 것은 그리기 전에 알아야 할 것들(크기·형식·업로드
 * 완료 여부)이고, 실제 이미지를 볼 때 앱이 {@code GET /v1/assets/{id}/read-url}로 주소를 받아 간다.
 *
 * <p>{@code objectKey}는 담지 않는다. 버킷 안의 경로는 서버의 사정이고, 앱이 알아야 할 것은 id뿐이다.
 */
public record SourceAssetResponse(UUID id, AssetType type, String mimeType, long sizeBytes, AssetStatus status) {

    static SourceAssetResponse from(Asset asset) {
        return new SourceAssetResponse(asset.id(), asset.type(), asset.mimeType(), asset.sizeBytes(), asset.status());
    }

    static List<SourceAssetResponse> from(List<Asset> assets) {
        return assets.stream().map(SourceAssetResponse::from).toList();
    }
}
