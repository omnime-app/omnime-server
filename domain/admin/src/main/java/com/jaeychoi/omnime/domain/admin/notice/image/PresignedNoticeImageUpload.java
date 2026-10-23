package com.jaeychoi.omnime.domain.admin.notice.image;

import java.net.URI;
import java.time.Instant;

public record PresignedNoticeImageUpload(URI uploadUrl, Instant expiresAt) {}
