package com.jaeychoi.omnime.domain.admin.notice;

import java.time.Instant;

/**
 * 새로 쓰는 공지. <b>{@code publishedAt}을 운영자가 정한다</b> — 앞으로 두면 그때까지 사용자에게
 * 보이지 않으므로 예약 발행이 따로 필요하지 않다.
 */
public record NoticeDraft(String title, String content, boolean pinned, Instant publishedAt) {}
