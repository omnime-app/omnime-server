package com.jaeychoi.omnime.domain.user.auth.port;

import java.util.UUID;

import com.jaeychoi.omnime.domain.user.auth.model.AccessToken;

/**
 * 인증된 사용자에게 이 서비스의 액세스 토큰을 발급하는 포트.
 *
 * <p>도메인은 토큰이 JWT인지, 어떤 알고리즘으로 서명되는지 알지 못한다.
 */
public interface TokenIssuer {

    AccessToken issueAccessToken(UUID userId);
}
