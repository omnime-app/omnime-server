package com.jaeychoi.omnime.domain.asset;

import java.net.URI;
import java.time.Instant;

public record PresignedUpload(URI uploadUrl, Instant expiresAt) {}
