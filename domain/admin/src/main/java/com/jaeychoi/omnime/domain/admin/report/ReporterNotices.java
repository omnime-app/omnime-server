package com.jaeychoi.omnime.domain.admin.report;

import java.util.List;

/**
 * 신고한 사람에게 "신고를 처리했어요."를 보낸다(기획 2026-10-08 Q7 — 무엇을 했는지는 말하지 않는다). 알림은 다른 모듈의 것이라
 * {@code app:api}가 채우고, 처리한 트랜잭션이 커밋된 뒤에 보낸다. 한 사람에게는 한 번만 — 같은 대상을 두 번 신고했어도.
 */
@FunctionalInterface
public interface ReporterNotices {

    void resolved(List<ClosedReport> closed);
}
