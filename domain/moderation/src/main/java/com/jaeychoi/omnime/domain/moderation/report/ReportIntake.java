package com.jaeychoi.omnime.domain.moderation.report;

/**
 * 새 신고 줄이 저장된 뒤 운영 쪽에 넘긴다(문의·신고 운영, 기획 2026-10-28). 24시간 안의 같은 신고로 합쳐진 것은 넘기지 않는다 — 새 일이
 * 아니다. 받는 쪽은 다른 모듈이라 {@code app:api}가 채운다. 넘기다 실패해도 신고는 실패하지 않는다.
 */
@FunctionalInterface
public interface ReportIntake {

    void received(Report report);

    ReportIntake NONE = report -> {};
}
