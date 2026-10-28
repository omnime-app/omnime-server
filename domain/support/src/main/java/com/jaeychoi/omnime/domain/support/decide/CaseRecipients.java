package com.jaeychoi.omnime.domain.support.decide;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.support.SupportCase;

/** 건에서 받는 사람을 찾는다. 모델이 고르지 않는다 — 문의는 문의한 사람, 신고는 그 대상을 신고하고 기다리는 사람들. */
public interface CaseRecipients {

    /** 이 대상을 신고하고 처리를 기다리는 사람들과 각자의 처리 대기 중 첫 신고. 한 사람은 한 번만, 먼저 신고한 사람부터. */
    List<PendingReporter> pendingReporters(SupportCase.ReportTarget target);

    /** 이 대상의 처리 대기 신고 하나. 신고 처리는 신고 하나를 가리켜 부르고, 같은 대상의 기다리던 신고를 함께 닫는다. */
    Optional<UUID> anyPendingReport(SupportCase.ReportTarget target);

    /** 문의 제목. 중간 안내 알림 본문에 인용한다. */
    Optional<String> inquiryTitle(UUID inquiryId);
}
