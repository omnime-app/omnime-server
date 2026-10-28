package com.jaeychoi.omnime.domain.support.investigate;

import java.util.Optional;

import com.jaeychoi.omnime.domain.support.SupportCase;

/** 조사 에이전트. 범위는 건에서 서버가 정한다 — 그 사용자, 그 문의·신고 무렵. 실패하면 비어 있다. */
public interface CaseInvestigator {

    Optional<SubmittedInvestigation> investigate(SupportCase supportCase);
}
