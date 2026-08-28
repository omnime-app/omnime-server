package com.jaeychoi.omnime.domain.inquiry;

/**
 * 문의 처리 상태. 접수(RECEIVED) 이후 답변/처리 플로우는 이 유스케이스의 범위 밖이라 값을 미리 늘리지
 * 않는다.
 */
public enum InquiryStatus {
    RECEIVED
}
