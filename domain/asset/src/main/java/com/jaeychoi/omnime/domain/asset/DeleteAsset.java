package com.jaeychoi.omnime.domain.asset;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 자산 하나를 지운다 — 저장소의 파일과 그 행을 함께. 프로필 사진을 바꾸거나 지울 때 옛 사진을 치우는 자리다.
 *
 * <p><b>파일을 먼저 지우고 행을 지운다.</b> 거꾸로 하면 파일 삭제가 실패했을 때 그 파일을 가리키는 행이 사라져 다시 찾을 길이 없다.
 * 파일만 지워지고 행 삭제가 실패하면 빈 주소를 가리키는 행이 남지만, 그 행은 계정을 지울 때 함께 사라진다. 이미 없는 파일을 지우는
 * 것은 오류가 아니므로 다시 불러도 된다.
 *
 * <p>소유자를 함께 본다. 남의 자산이거나 이미 없으면 아무 일도 하지 않는다.
 *
 * <p><b>아직 다른 자리가 가리키는 자산은 지우지 않는다</b>({@link AssetRepository#isReferenced}). 같은 사진을 모임 대표 사진으로도
 * 쓰고 있으면, 프로필 사진에서 빼는 것은 연결을 끊는 것일 뿐이다. 그래서 부르는 쪽은 <b>자기 연결을 먼저 끊고</b> 여기를 부른다.
 */
@RequiredArgsConstructor
public class DeleteAsset {

    private final AssetRepository assets;
    private final AssetStorage storage;

    public void delete(UUID ownerId, UUID assetId) {
        assets.findByIdAndUserId(assetId, ownerId)
                .filter(asset -> !assets.isReferenced(asset.id()))
                .ifPresent(asset -> {
                    storage.delete(asset.objectKey(), asset.type().visibility());
                    assets.deleteById(asset.id());
                });
    }
}
