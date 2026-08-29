package com.jaeychoi.omnime.domain.asset;

import java.net.URI;
import java.util.UUID;

public record CompletedAssetUpload(UUID assetId, AssetStatus status, URI url) {}
