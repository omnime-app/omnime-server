package com.jaeychoi.omnime.domain.admin.inquiry;

import java.util.UUID;

/**
 * 문의한 사람에게 "문의에 답변이 왔어요"를 보낸다(기획 2026-10-28 문의함 Q1). 알림은 다른 모듈의 것이라 {@code app:api}가 채우고, 답을 적은
 * 트랜잭션이 커밋된 뒤에 보낸다. 문의 하나에 한 번만.
 */
@FunctionalInterface
public interface InquiryAnswerNotices {

    /**
     * @param userId 문의한 사람
     * @param title 문의 제목 — 알림 본문에 인용한다
     */
    void answered(UUID userId, UUID inquiryId, String title);
}
