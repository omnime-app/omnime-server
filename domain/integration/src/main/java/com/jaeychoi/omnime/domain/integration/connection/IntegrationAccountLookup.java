package com.jaeychoi.omnime.domain.integration.connection;

/**
 * 연동한 외부 계정이 누구인지 제공자에게 직접 묻는 포트.
 *
 * <p>id_token으로 확인하지 않는다. Webex Integration의 스코프 카탈로그에는 OIDC 스코프(openid,
 * email, profile)가 없어서 요청하면 {@code invalid_scope}로 거절당한다. 대신 발급된 액세스 토큰으로
 * 제공자의 "내 정보" API를 부른다.
 */
public interface IntegrationAccountLookup {

    IntegrationIdentity lookup(String providerKey, String accessToken);
}
