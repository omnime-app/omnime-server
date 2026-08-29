package com.jaeychoi.omnime.domain.integration;

/**
 * 연동한 외부 계정의 신원. 제공자의 "내 정보" API에서 얻는다.
 *
 * <p>{@code subject}는 제공자 안에서만 유일하다. 로그인 계정과 엮지 않는다 — 연동은 이 사용자가
 * 가진 부가 자원이지 다른 신원이 아니다.
 */
public record IntegrationIdentity(String subject, String email) {}
