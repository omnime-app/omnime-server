package com.jaeychoi.omnime.domain.admin.notice.image;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

public record RequestedNoticeImageUpload(UUID imageId, URI uploadUrl, Instant expiresAt) {}
