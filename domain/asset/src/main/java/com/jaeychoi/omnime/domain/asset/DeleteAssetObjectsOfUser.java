package com.jaeychoi.omnime.domain.asset;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 한 사용자가 올린 파일을 저장소에서 지운다. 탈퇴 계정의 보관 기간이 끝났을 때 쓴다.
 *
 * <p><b>자산 행은 남긴다.</b> 행은 사용자 행과 함께 {@code ON DELETE CASCADE}로 지워진다. 여기서 행을
 * 먼저 지우면 파일 하나를 못 지우고 멈췄을 때 남은 파일을 다시 찾을 수 없다.
 *
 * <p>하나라도 실패하면 곧바로 던진다. 이미 지운 파일을 다시 지우는 것은 오류가 아니므로 처음부터 다시
 * 돌리면 된다.
 */
@RequiredArgsConstructor
public class DeleteAssetObjectsOfUser {

    private final AssetRepository assets;
    private final AssetStorage storage;

    public void deleteAll(UUID userId) {
        for (Asset asset : assets.findAllByUserId(userId)) {
            storage.delete(asset.objectKey(), asset.type().visibility());
        }
    }
}
