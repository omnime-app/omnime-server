package com.jaeychoi.omnime.domain.admin;

/**
 * 로그인 결과. 토큰과 그 주인을 함께 돌려준다.
 *
 * <p>토큰만 돌려주면 호출부가 누가 로그인했는지 알려고 계정을 한 번 더 읽어야 한다. 콘솔은
 * 로그인 직후 권한에 따라 다른 화면을 그리므로 그 정보가 매번 필요하다.
 */
public record AdminSession(Admin admin, AdminAccessToken token) {}
