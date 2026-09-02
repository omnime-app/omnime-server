package com.jaeychoi.omnime.domain.admin;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 로그인. 실패는 이유를 가리지 않고 하나로 묶어 {@link InvalidAdminCredentialsException}이 된다.
 *
 * <p>리프레시 토큰을 두지 않는다. 사용자 앱은 몇 주씩 로그인을 유지해야 하지만 관리 콘솔은 그럴
 * 이유가 없고, 회전 토큰을 하나 더 두면 그것을 훔쳐 갈 자리도 하나 더 생긴다. 만료되면 다시 로그인한다.
 */
@RequiredArgsConstructor
public class SignInAdmin {

    private final AdminRepository admins;
    private final AdminPasswordHasher passwords;
    private final AdminTokenIssuer tokens;
    private final RecordAdminAction audit;
    private final Clock clock;

    public AdminSession signIn(String email, String rawPassword, String ip) {
        Optional<Admin> found = admins.findByEmail(Admin.normalizeEmail(email));
        if (found.isEmpty()) {
            // 계정이 없어도 해시 한 번의 비용을 그대로 치른다. 건너뛰면 응답 시간이 이메일의
            // 등록 여부를 말해 준다.
            passwords.matchesNoAccount(rawPassword);
            throw new InvalidAdminCredentialsException();
        }

        Admin admin = found.get();
        if (!passwords.matches(rawPassword, admin.passwordHash())) {
            throw new InvalidAdminCredentialsException();
        }
        if (!admin.isActive()) {
            throw new InvalidAdminCredentialsException();
        }

        Instant now = clock.instant();
        admins.touchSignedInAt(admin.id(), now);
        audit.record(admin.id(), AdminAuditAction.SIGN_IN, ip);
        return new AdminSession(admin, tokens.issue(admin));
    }
}
