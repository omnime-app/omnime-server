package com.jaeychoi.omnime.domain.admin.inquiry;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 문의 한 건의 상세. <b>여는 순간을 감사 로그에 남긴다</b> — 문의 본문은 사용자가 직접 적은 글이고
 * 거기에는 계정 정보든 결제 내역이든 무엇이든 들어 있을 수 있다. 목록이 본문을 싣지 않는 것과 이
 * 기록은 한 쌍이다.
 *
 * <p><b>찾은 뒤에 남긴다.</b> 먼저 남기면 없는 id를 훑는 것만으로 기록이 쌓여, 실제 열람과 헛짚음이
 * 같은 무게로 섞인다.
 */
@RequiredArgsConstructor
public class GetAdminInquiry {

    static final String TARGET_TYPE = "inquiry";

    private final AdminInquiryRepository inquiries;
    private final RecordAdminAction audit;

    public AdminInquiryDetail byId(UUID adminId, UUID inquiryId, String ip) {
        AdminInquiryDetail detail =
                inquiries.findDetail(inquiryId).orElseThrow(() -> new AdminInquiryNotFoundException(inquiryId));
        audit.record(adminId, AdminAuditAction.VIEW_INQUIRY, TARGET_TYPE, inquiryId, ip);
        return detail;
    }
}
