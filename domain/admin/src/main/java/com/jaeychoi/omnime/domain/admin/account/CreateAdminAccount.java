package com.jaeychoi.omnime.domain.admin.account;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminPasswordHasher;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 계정을 만든다(OWNER만). 로그인은 지금처럼 이메일 + 비밀번호(bcrypt)다 — 만드는 OWNER가 초기 비밀번호를 정해 따로 전한다.
 *
 * <p><b>비밀번호 평문은 해시로 바꾸는 순간 말고는 어디에도 남지 않는다.</b> 감사 로그 detail에는 역할만, 오류 응답·로그에는 칸 이름만
 * 실린다(검증 실패 처리가 값을 싣지 않는다). 이메일도 detail에 넣지 않는다 — 대상 id로 찾을 수 있다.
 */
@RequiredArgsConstructor
public class CreateAdminAccount {

    static final int MIN_PASSWORD_LENGTH = 12;

    /** bcrypt는 72바이트 뒤를 버린다(Spring Security는 거절한다). 한글은 한 글자가 3바이트라 글자 수가 아니라 바이트로 잰다. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final AdminAccounts accounts;
    private final AdminPasswordHasher passwords;
    private final RecordAdminAction audit;
    private final Clock clock;

    /**
     * @throws AdminAccountRefusedException 비밀번호 길이가 맞지 않는다(400 {@code ADMIN_PASSWORD_INVALID})
     * @throws AdminEmailTakenException 같은 이메일의 계정이 있다(409)
     * @throws com.jaeychoi.omnime.domain.admin.AdminAccessDeniedException 하는 사람이 지금은 활성 OWNER가 아니다(403)
     */
    @Transactional
    public AdminAccount create(UUID actorId, String email, String rawPassword, AdminRole role, String ip) {
        Objects.requireNonNull(role, "role");
        requireUsablePassword(rawPassword);
        accounts.lock();
        AdminAccountGuard guard = new AdminAccountGuard(accounts);
        guard.requireActiveOwner(actorId);

        Admin admin = Admin.create(email, passwords.hash(rawPassword), role, clock.instant());
        if (!accounts.insert(admin)) {
            throw new AdminEmailTakenException();
        }
        audit.record(
                actorId,
                AdminAuditAction.MANAGE_ADMIN,
                AdminAccountGuard.TARGET_TYPE,
                admin.id(),
                ip,
                "create role=" + role);
        return accounts.find(admin.id()).orElseThrow(() -> new AdminAccountNotFoundException(admin.id()));
    }

    private static void requireUsablePassword(String rawPassword) {
        if (rawPassword == null
                || rawPassword.codePointCount(0, rawPassword.length()) < MIN_PASSWORD_LENGTH
                || rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new AdminAccountRefusedException(
                    AdminAccountRefusedException.Reason.PASSWORD,
                    "password must be at least " + MIN_PASSWORD_LENGTH + " characters and at most " + MAX_PASSWORD_BYTES
                            + " bytes");
        }
    }
}
