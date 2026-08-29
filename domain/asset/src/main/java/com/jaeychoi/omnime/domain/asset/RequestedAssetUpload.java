package com.jaeychoi.omnime.domain.asset;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

public record RequestedAssetUpload(UUID assetId, URI uploadUrl, String objectKey, Instant expiresAt) {}
