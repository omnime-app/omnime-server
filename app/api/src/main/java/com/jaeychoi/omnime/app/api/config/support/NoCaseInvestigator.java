package com.jaeychoi.omnime.app.api.config.support;

import java.util.Optional;

import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.investigate.CaseInvestigator;
import com.jaeychoi.omnime.domain.support.investigate.SubmittedInvestigation;

/** 조사 에이전트가 붙기 전의 자리. 늘 비어 있다 — 조사를 켜도 "조사하지 못했어요"로 돌아온다. 에이전트가 붙으면 갈아 끼운다. */
public final class NoCaseInvestigator implements CaseInvestigator {

    @Override
    public Optional<SubmittedInvestigation> investigate(SupportCase supportCase) {
        return Optional.empty();
    }
}
