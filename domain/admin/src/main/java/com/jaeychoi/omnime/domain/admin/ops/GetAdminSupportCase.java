package com.jaeychoi.omnime.domain.admin.ops;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 문의·신고 상세의 "운영 건" 칸. 등급은 그 상세와 같다(VIEWER 이상). 감사 로그는 남기지 않는다 — 사용자가 쓴 글을 여는 순간은 문의 상세
 * ({@code VIEW_INQUIRY})·신고 원문 보기({@code VIEW_REPORT_ORIGINAL})이고, 이 칸은 그 곁에서 함께 열린다.
 */
@RequiredArgsConstructor
public class GetAdminSupportCase {

    private final AdminSupportCaseRepository cases;

    /** @throws AdminSupportCaseNotFoundException 건이 없다(404) — 스위치가 꺼졌던 때의 문의, 없는 문의 */
    public AdminSupportCase ofInquiry(UUID inquiryId) {
        return cases.forInquiry(inquiryId).orElseThrow(() -> new AdminSupportCaseNotFoundException(inquiryId));
    }

    /** @throws AdminSupportCaseNotFoundException 건이 없다(404) — 이 신고에 맞는 건이 없거나 없는 신고 */
    public AdminSupportCase ofReport(UUID reportId) {
        return cases.forReport(reportId).orElseThrow(() -> new AdminSupportCaseNotFoundException(reportId));
    }
}
