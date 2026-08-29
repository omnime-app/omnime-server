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
}
