package com.jaeychoi.omnime.domain.admin.report;

import java.util.UUID;

/**
 * 처리하며 닫은 신고 한 건 — 신고한 사람에게 "신고를 처리했어요"를 보낸다. 조치({@code resolution})는 신고한 사람에게 남길 말을 고르는 데만
 * 쓰고 알리지 않는다.
 */
public record ClosedReport(UUID reportId, UUID reporterId, ReportResolution resolution) {}
