package com.jaeychoi.omnime.domain.inquiry;

/**
 * 문의 처리 상태. 둘뿐인 이유는 사용자가 알아야 하는 것이 "답을 받았나"뿐이기 때문이다 — 담당자
 * 배정이나 보류 같은 내부 진행은 콘솔 안의 일이라 사용자에게 보이는 상태로 만들지 않는다.
 */
public enum InquiryStatus {
    RECEIVED,
    ANSWERED
}
