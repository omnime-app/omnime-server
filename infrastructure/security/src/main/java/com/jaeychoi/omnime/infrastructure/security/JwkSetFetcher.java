package com.jaeychoi.omnime.infrastructure.security;

import java.net.URI;

import com.nimbusds.jose.jwk.JWKSet;

/** JWKS 문서를 가져온다. 테스트에서 네트워크 없이 갈아끼우기 위한 이음새다. */
public interface JwkSetFetcher {

    JWKSet fetch(URI jwksUri);
}
