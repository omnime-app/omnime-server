package com.jaeychoi.omnime.domain.asset;

import com.jaeychoi.omnime.support.common.DomainException;

public class UnsupportedAssetMimeTypeException extends DomainException {

    public UnsupportedAssetMimeTypeException(AssetType type, String mimeType) {
        super("Mime type " + mimeType + " is not allowed for asset type " + type);
    }
}
