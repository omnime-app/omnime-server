package com.jaeychoi.omnime.domain.notice;

import java.time.Instant;
import java.util.UUID;

/** 공지 상세. 목록과 달리 본문을 포함한다. */
public record Notice(UUID id, String title, String content, boolean pinned, Instant publishedAt) {}
