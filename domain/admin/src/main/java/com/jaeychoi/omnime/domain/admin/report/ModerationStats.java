package com.jaeychoi.omnime.domain.admin.report;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 신고·차단 현황(서버 표). 접수·처리·차단은 기간 안의 것, 대기는 지금의 것이다.
 *
 * @param reportsByTarget 기간 안에 접수한 신고의 대상 종류별 수
 * @param reportsByReason 사유별 수
 * @param resolvedInWindow 기간 안에 처리한 신고 수
 * @param timeToResolve 기간 안에 처리한 신고가 접수부터 처리까지 걸린 시간 분포 — under_1h·1_6h·6_24h·1_3d·over_3d
 * @param resolvedWithin24h 그중 24시간 안에 처리한 비율(처리 목표, Q5). 처리한 것이 없으면 비어 있다
 * @param pendingNow 지금 처리 대기
 * @param pendingOver24h 그중 24시간을 넘긴 것
 * @param blocksInWindow 기간 안에 새로 생긴 차단
 * @param activeBlocks 지금 남아 있는 차단
 */
public record ModerationStats(
        MetricWindow window,
        List<LabelCount> reportsByTarget,
        List<LabelCount> reportsByReason,
        long resolvedInWindow,
        List<LabelCount> timeToResolve,
        Double resolvedWithin24h,
        long pendingNow,
        long pendingOver24h,
        long blocksInWindow,
        long activeBlocks) {

    public ModerationStats {
        reportsByTarget = List.copyOf(reportsByTarget);
        reportsByReason = List.copyOf(reportsByReason);
        timeToResolve = List.copyOf(timeToResolve);
    }
}
