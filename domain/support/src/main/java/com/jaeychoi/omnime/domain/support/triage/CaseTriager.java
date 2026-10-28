package com.jaeychoi.omnime.domain.support.triage;

import java.util.Optional;

import com.jaeychoi.omnime.domain.support.SupportCase;

/** 분류 에이전트. 판단하지 못했거나 실패하면 비어 있다 — 그러면 건은 정해진 말만 단 채 사람에게 간다. */
public interface CaseTriager {

    Optional<InquiryTriage> triageInquiry(SupportCase supportCase);

    Optional<ReportTriage> triageReport(SupportCase supportCase);
}
