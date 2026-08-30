package com.jaeychoi.omnime.infrastructure.integration;

import java.security.SecureRandom;
import java.util.Base64;

import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationStateGenerator;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * {@code state}를 {@link SecureRandom}으로 만든다.
 *
 * <p>32바이트를 base64url로 적으면 43자다. 패딩 {@code =}는 뺀다 — URL에 그대로 들어가는 값이다.
 * 예측 가능한 값이면 공격자가 콜백을 위조할 수 있으므로 흐름마다 새로 만든다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class SecureRandomAuthorizationStateGenerator implements AuthorizationStateGenerator {

    private static final int RANDOM_BYTES = 32;

    private final SecureRandom random;

    @Override
    public String generate() {
        byte[] bytes = new byte[RANDOM_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
