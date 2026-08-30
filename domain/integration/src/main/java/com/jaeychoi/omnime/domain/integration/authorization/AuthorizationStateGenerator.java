package com.jaeychoi.omnime.domain.integration.authorization;

/**
 * 인가 흐름마다 예측 불가능한 {@code state}를 만드는 포트.
 *
 * <p>PKCE는 쓰지 않는다. Webex authorize 문서가 규정하는 파라미터는 {@code response_type},
 * {@code client_id}, {@code redirect_uri}, {@code scope}, {@code state} 다섯 개뿐이고 토큰 교환에도
 * {@code code_verifier}가 없다. 규정에 없는 값을 얹지 않는다.
 */
public interface AuthorizationStateGenerator {

    String generate();
}
