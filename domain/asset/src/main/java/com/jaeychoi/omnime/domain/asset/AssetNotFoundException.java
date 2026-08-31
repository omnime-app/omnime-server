package com.jaeychoi.omnime.domain.asset;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * id가 없거나, 있지만 다른 사용자 소유인 경우다. {@code ScheduleNotFoundException}과 같은 이유로
 * 둘을 구분해서 노출하지 않는다 — 403 대신 404로 존재 여부를 감춘다.
 */
public class AssetNotFoundException extends DomainException {

    public AssetNotFoundException(UUID assetId) {
        super("Asset not found: " + assetId);
    }

    private AssetNotFoundException(String message) {
        super(message);
    }

    /**
     * 객체 키로 찾지 못했을 때. <b>키를 메시지에 싣지 않는다</b> — 클라이언트가 보낸 문자열이고,
     * 남의 키를 적어 보낸 경우 그것을 되돌려 주면 어느 키가 실재하는지 떠보는 실마리가 된다.
     */
    public static AssetNotFoundException byObjectKey() {
        return new AssetNotFoundException("Asset not found for the requested object key");
    }
}
