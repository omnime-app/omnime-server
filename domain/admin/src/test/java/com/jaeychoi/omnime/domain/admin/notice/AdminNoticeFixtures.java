package com.jaeychoi.omnime.domain.admin.notice;

import java.time.Instant;
import java.util.UUID;

/** 시험이 공지 한 건을 만들 때 쓰는 자리. 시각과 id를 매번 손으로 적으면 읽을 것이 늘기만 한다. */
final class AdminNoticeFixtures {

    static final Instant CREATED_AT = Instant.parse("2026-09-06T00:00:00Z");

    private AdminNoticeFixtures() {}

    static AdminNoticeDetail published(UUID id, Instant publishedAt) {
        return new AdminNoticeDetail(id, "점검 안내", "오늘 새벽 2시부터 30분간 점검합니다", false, publishedAt, CREATED_AT);
    }
}
