package com.jaeychoi.omnime.domain.inquiry;

/**
 * 문의가 저장된 뒤 운영 쪽에 넘긴다(문의·신고 운영, 기획 2026-10-28). 받는 쪽은 다른 모듈이라 {@code app:api}가 채운다.
 *
 * <p><b>넘기다 실패해도 접수는 실패하지 않는다</b> — 사용자가 보낸 문의는 이미 저장됐고 콘솔에서 보인다. 실패를 알리는 일은 채우는 쪽이
 * 한다.
 */
@FunctionalInterface
public interface InquiryIntake {

    void received(Inquiry inquiry);

    InquiryIntake NONE = inquiry -> {};
}
