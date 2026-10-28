package com.jaeychoi.omnime.app.api.config;

import java.util.Optional;

import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.triage.CaseTriager;
import com.jaeychoi.omnime.domain.support.triage.InquiryTriage;
import com.jaeychoi.omnime.domain.support.triage.ReportTriage;

/**
 * 분류 에이전트가 붙기 전의 자리. 늘 "판단하지 못했다"를 돌려준다 — 분류를 켜도 건은 정해진 말만 단 채 사람에게 간다. 에이전트가 붙으면
 * 이 빈을 갈아 끼운다.
 */
final class NoCaseTriager implements CaseTriager {

    @Override
    public Optional<InquiryTriage> triageInquiry(SupportCase supportCase) {
        return Optional.empty();
    }

    @Override
    public Optional<ReportTriage> triageReport(SupportCase supportCase) {
        return Optional.empty();
    }
}
