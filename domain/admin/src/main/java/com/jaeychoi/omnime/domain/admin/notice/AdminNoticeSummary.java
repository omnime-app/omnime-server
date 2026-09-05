package com.jaeychoi.omnime.domain.admin.notice;

import java.time.Instant;
import java.util.UUID;

/**
 * 공지 목록 한 줄. <b>본문이 없다.</b> 목록은 "무엇이 올라가 있나"까지만 답한다.
 *
 * <p>{@code publishedAt}이 앞으로면 아직 사용자에게 보이지 않는다 — 사용자용 조회가 그 시각이 지난
 * 것만 준다. 그 사실이 목록에서 보여야 운영자가 "썼는데 왜 안 보이지"를 겪지 않는다.
 */
public record AdminNoticeSummary(UUID id, String title, boolean pinned, Instant publishedAt, Instant createdAt) {}
