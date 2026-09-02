package com.jaeychoi.omnime.domain.admin;

import java.time.Clock;
import java.util.Optional;

import lombok.RequiredArgsConstructor;

/**
 * 첫 OWNER 계정을 만든다. 관리자에게는 가입 엔드포인트가 없으므로, 최초 계정은 어딘가에서 와야 한다.
 *
 * <p>선택지는 셋이었다 — 마이그레이션에 해시를 박아 두는 것, 가입 엔드포인트를 여는 것, 그리고
 * 기동 시 환경변수로 만드는 것. 첫째는 해시가 git에 남고 모든 환경이 같은 비밀번호로 열린다.
 * 둘째는 인터넷에 열린 계정 생성 경로가 생긴다. 셋째만 비밀값이 환경에 머문다.
 *
 * <p><b>이미 계정이 하나라도 있으면 아무것도 하지 않는다.</b> 환경변수를 지우지 않은 채로 재기동해도
 * 계정이 덮어써지지 않아야, 운영에서 비밀번호를 바꾼 것이 배포 한 번으로 되돌아가지 않는다.
 */
@RequiredArgsConstructor
public class BootstrapAdmin {

    private final AdminRepository admins;
    private final AdminPasswordHasher passwords;
    private final Clock clock;

    /** 계정을 만들었으면 그 계정을, 만들지 않았으면 빈 값을 돌려준다. */
    public Optional<Admin> bootstrap(String email, String rawPassword) {
        if (email == null || email.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            return Optional.empty();
        }
        if (!admins.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(
                admins.save(Admin.create(email, passwords.hash(rawPassword), AdminRole.OWNER, clock.instant())));
    }
}
