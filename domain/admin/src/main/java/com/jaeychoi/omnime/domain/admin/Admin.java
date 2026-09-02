package com.jaeychoi.omnime.domain.admin;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 관리자 계정. 사용자({@code domain:user})와 신원 체계가 갈려 있다 — 사용자는 소셜 로그인으로만
 * 만들어지고 비밀번호를 갖지 않는다.
 */
public record Admin(
        UUID id,
        String email,
        String passwordHash,
        AdminRole role,
        AdminStatus status,
        Instant lastSignedInAt,
        Instant createdAt) {

    public static Admin create(String email, String passwordHash, AdminRole role, Instant now) {
        return new Admin(UuidV7.generate(), normalizeEmail(email), passwordHash, role, AdminStatus.ACTIVE, null, now);
    }

    /**
     * 이메일을 소문자로 접는다. 유일 인덱스가 {@code lower(email)} 위에 있으므로 저장 전에 같은
     * 형태로 맞춰야, 대소문자만 다른 이메일로 로그인했을 때도 같은 계정을 찾는다.
     */
    public static String normalizeEmail(String email) {
        return email == null ? null : email.strip().toLowerCase(java.util.Locale.ROOT);
    }

    public boolean isActive() {
        return status == AdminStatus.ACTIVE;
    }
}
