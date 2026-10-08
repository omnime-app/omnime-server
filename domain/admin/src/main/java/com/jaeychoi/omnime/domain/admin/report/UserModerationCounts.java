package com.jaeychoi.omnime.domain.admin.report;

import java.util.UUID;

/** 회원 상세의 신고·차단 수를 센다. 내용은 싣지 않는다 — 수만. */
@FunctionalInterface
public interface UserModerationCounts {

    AdminUserModeration of(UUID userId);
}
