package com.jaeychoi.omnime.domain.user.auth.port;

import java.util.UUID;

/**
 * 탈퇴 유예 중인 계정을 되살릴 때만 쓰는 짧은 토큰.
 *
 * <p><b>소셜 인증을 방금 마친 사람에게만 발급한다.</b> 로그인 응답이 이 토큰을 들고 나가고, 복구 요청은
 * 이 토큰 하나만 받는다 — 요청 본문이 사용자 id를 보내와도 믿지 않는다.
 */
public interface RestoreTokenService {

    String issue(UUID userId);

    UUID verify(String restoreToken);
}
