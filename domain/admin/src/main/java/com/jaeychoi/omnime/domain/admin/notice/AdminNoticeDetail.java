package com.jaeychoi.omnime.domain.admin.notice;

import java.time.Instant;
import java.util.UUID;

/** 공지 한 건 전체. 쓰기와 편집이 돌려주는 것도 이 모양이라 화면이 저장 직후 값을 다시 읽지 않는다. */
public record AdminNoticeDetail(
        UUID id, String title, String content, boolean pinned, Instant publishedAt, Instant createdAt) {}
