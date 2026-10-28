package com.jaeychoi.omnime.domain.moderation.report.inbox;

import java.time.Instant;

/** 처리 전에 운영자가 보낸 중간 안내 한 줄. 보낸 관리자는 싣지 않는다. 글은 정해진 말이라 대상이나 다른 신고자를 담지 않는다. */
public record ReportNote(String body, Instant createdAt) {}
