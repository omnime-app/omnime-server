package com.jaeychoi.omnime.domain.admin.report;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PageRequest;

/** 운영 콘솔의 신고. 대상의 글은 가려서 주고, 원문은 {@link #original}만 준다. */
public interface AdminReportRepository {

    /**
     * @param status {@code PENDING}·{@code ACTIONED}·{@code DISMISSED}. 비어 있으면 전부
     * @return 처리 대기는 오래 기다린 차례, 그 밖은 최근 차례
     */
    AdminReportPage list(String status, Instant now, PageRequest page);

    Optional<AdminReportDetail> detail(UUID reportId);

    Optional<AdminReportOriginal> original(UUID reportId);

    Optional<ReportRef> find(UUID reportId);

    /** 같은 대상의 처리 대기 신고를 모두 닫는다. 이미 닫힌 것은 건드리지 않는다. */
    List<ClosedReport> closePending(
            String targetType, UUID targetId, ReportResolution resolution, UUID adminId, Instant at);
}
