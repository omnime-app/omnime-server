package com.jaeychoi.omnime.domain.user.consent;

/**
 * 온보딩 동의 항목. {@code AGE_14_OVER}, {@code TERMS_OF_SERVICE}, {@code PRIVACY_POLICY}는 필수고
 * {@code MARKETING}만 선택이다.
 */
public enum ConsentType {
    AGE_14_OVER,
    TERMS_OF_SERVICE,
    PRIVACY_POLICY,
    MARKETING
}
