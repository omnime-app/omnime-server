package com.jaeychoi.omnime.infrastructure.security;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.jaeychoi.omnime.domain.admin.AdminPasswordHasher;

final class BCryptAdminPasswordHasher implements AdminPasswordHasher {

    private final BCryptPasswordEncoder encoder;

    /**
     * 계정이 없을 때 비교할 상대. 기동 시 한 번 만들어 두면 상수를 코드에 박지 않고도 같은 비용을
     * 낼 수 있다 — 원문은 아무도 모르는 값이라 이 해시로 로그인되는 계정은 없다.
     */
    private final String decoyHash;

    BCryptAdminPasswordHasher(BCryptPasswordEncoder encoder) {
        this.encoder = encoder;
        this.decoyHash = encoder.encode(java.util.UUID.randomUUID().toString());
    }

    @Override
    public String hash(String rawPassword) {
        return encoder.encode(rawPassword);
    }

    @Override
    public boolean matches(String rawPassword, String passwordHash) {
        return encoder.matches(rawPassword, passwordHash);
    }

    @Override
    public boolean matchesNoAccount(String rawPassword) {
        return encoder.matches(rawPassword, decoyHash);
    }
}
