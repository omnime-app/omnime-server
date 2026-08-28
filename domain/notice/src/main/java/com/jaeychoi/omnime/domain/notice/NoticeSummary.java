package com.jaeychoi.omnime.domain.notice;

import java.time.Instant;
import java.util.UUID;

/** 목록에 내려주는 요약. 본문(content)은 담지 않는다. */
public record NoticeSummary(UUID id, String title, boolean pinned, Instant publishedAt) {}
