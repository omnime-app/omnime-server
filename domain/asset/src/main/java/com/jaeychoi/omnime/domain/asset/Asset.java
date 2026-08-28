package com.jaeychoi.omnime.domain.asset;

import java.util.UUID;

public record Asset(UUID id, UUID ownerId, AssetType type, String objectKey, String mimeType) {}
