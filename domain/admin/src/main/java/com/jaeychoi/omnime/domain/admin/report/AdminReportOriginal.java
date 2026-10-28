package com.jaeychoi.omnime.domain.admin.report;

import java.util.Map;
import java.util.UUID;

/**
 * 신고 대상의 원문 — 운영자가 "원문 보기"를 눌렀을 때만 연다(감사 로그 {@code VIEW_REPORT_ORIGINAL}). 대상이 사라졌으면 칸이 비어 있다.
 *
 * @param fields 모임은 {@code name}·{@code description}, 사용자는 {@code nickname}, 모임 일정은 {@code title}·{@code location}·
 *     {@code description}, 일정 조율은 {@code title}·{@code location}·{@code notes}. 비어 있는 칸은 빠진다
 * @param targetDeleted 신고된 모임 일정을 주인이 그 뒤에 지웠다(지움 표시). 원문은 증거로 그대로 보인다
 */
public record AdminReportOriginal(
        UUID reportId, String targetType, UUID targetId, Map<String, String> fields, boolean targetDeleted) {

    public AdminReportOriginal {
        fields = Map.copyOf(fields);
    }
}
