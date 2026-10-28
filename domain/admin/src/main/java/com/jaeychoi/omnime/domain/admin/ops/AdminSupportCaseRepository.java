package com.jaeychoi.omnime.domain.admin.ops;

import java.util.Optional;
import java.util.UUID;

/** 문의·신고 하나에 딸린 운영 건 읽기. */
public interface AdminSupportCaseRepository {

    /** 이 문의의 건. 문의 하나에 건은 많아야 하나다. */
    Optional<AdminSupportCase> forInquiry(UUID inquiryId);

    /**
     * 이 신고의 건. 신고는 같은 대상끼리 건 하나로 모이므로 대상으로 찾는다.
     *
     * <ul>
     *   <li>처리 대기인 신고 — 그 대상의 열린 건.
     *   <li>처리한 신고 — 그 대상의 닫힌 건 가운데 이 신고가 기다리던 동안 살아 있던 것(신고를 처리한 때보다 먼저 열렸고, 신고가 들어온 뒤에
     *       닫힌 것), 그중 닫힌 때가 신고를 처리한 때에 가장 가까운 것. 건을 닫으면 같은 대상의 신고가 함께 처리되므로(또는 콘솔에서 처리하면
     *       건이 함께 닫히므로) 그 건이 이 신고를 닫은 건이다.
     * </ul>
     */
    Optional<AdminSupportCase> forReport(UUID reportId);
}
