package com.jaeychoi.omnime.domain.admin.report;

import java.util.UUID;

/** 처리하며 닫은 신고 한 건 — 신고한 사람에게 "신고를 처리했어요"를 보낸다. */
public record ClosedReport(UUID reportId, UUID reporterId) {}
