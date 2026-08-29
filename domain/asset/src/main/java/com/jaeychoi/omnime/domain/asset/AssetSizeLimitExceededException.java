package com.jaeychoi.omnime.domain.asset;

import com.jaeychoi.omnime.support.common.DomainException;

public class AssetSizeLimitExceededException extends DomainException {

    public AssetSizeLimitExceededException(AssetType type, long sizeBytes) {
        super("Size " + sizeBytes + " exceeds the limit of " + type.maxSizeBytes() + " bytes for asset type " + type);
    }
}
