package com.jaeychoi.omnime.infrastructure.security;

import java.net.URI;
import java.text.ParseException;

import org.springframework.web.client.RestClient;

import com.nimbusds.jose.jwk.JWKSet;

final class HttpJwkSetFetcher implements JwkSetFetcher {

    private final RestClient restClient;

    HttpJwkSetFetcher(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public JWKSet fetch(URI jwksUri) {
        String body = restClient.get().uri(jwksUri).retrieve().body(String.class);
        try {
            return JWKSet.parse(body);
        } catch (ParseException e) {
            throw new IllegalStateException("JWKS 응답을 파싱하지 못했다: " + jwksUri, e);
        }
    }
}
