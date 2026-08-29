package com.jaeychoi.omnime.domain.integration;

/**
 * 연동한 외부 계정의 신원. 제공자의 "내 정보" API에서 얻는다.
 *
 * <p>{@code subject}는 제공자 안에서만 유일하다. 로그인 계정과 엮지 않는다 — 연동은 이 사용자가
 * 가진 부가 자원이지 다른 신원이 아니다.
 *
 * <p>{@code label}은 사용자가 연동 목록에서 이 계정을 알아볼 이름이다. 같은 제공자를 여러 번 연동할 수
 * 있으면(Slack 워크스페이스) 제공자 이름만으로는 무엇이 무엇인지 알 수 없다. 주지 않는 제공자도
 * 있으므로 비어 있을 수 있고, 그러면 앱이 제공자 이름만 보여준다.
 */
public record IntegrationIdentity(String subject, String email, String label) {}
